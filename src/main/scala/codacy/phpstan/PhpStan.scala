package codacy.phpstan

import java.io.File
import java.nio.file.{Path, Paths}

import com.codacy.plugins.api.{Options, Source}
import com.codacy.plugins.api.results.{Pattern, Result, Tool}
import com.codacy.tools.scala.seed.utils.{CommandRunner, FileHelper}
import com.codacy.tools.scala.seed.utils.ToolHelper._
import play.api.libs.json.{JsObject, JsValue, Json}

import scala.util.{Properties, Try}

object PhpStan extends Tool {

  // Real PHPStan precedence order (first match wins) when it resolves its own config file - we
  // replicate this search ourselves (see resolveConfig) rather than trusting phpstan's own
  // CWD-only auto-discovery, same reasoning as codacy-php-cs-fixer. Kept as a Seq (not a Set) and
  // searched one name at a time in this exact order, since with 6 candidate names a repo could
  // plausibly have more than one present at once (e.g. both a committed `phpstan.neon.dist` and a
  // gitignored local `phpstan.neon` override) - unlike php-cs-fixer's 2-name case where this never
  // mattered in practice.
  private[this] val configFilenamesInPriorityOrder =
    Seq(".phpstan.neon", "phpstan.neon", ".phpstan.neon.dist", "phpstan.neon.dist", ".phpstan.dist.neon", "phpstan.dist.neon")

  def apply(source: Source.Directory,
            configuration: Option[List[Pattern.Definition]],
            files: Option[Set[Source.File]],
            options: Map[Options.Key, Options.Value]
  )(implicit specification: Tool.Specification): Try[List[Result]] = {
    Try {
      val fullConfig = configuration.withDefaultParameters
      val filesToLint: List[String] = files.fold(List(source.toString)) { paths =>
        paths.map(_.toString).toList
      }

      val configPath = resolveConfig(fullConfig, source)
      val command = List("phpstan", "analyse", "-c", configPath.toString, "--error-format=json", "--no-progress") ++ filesToLint

      CommandRunner.exec(command, Option(new File(source.path))) match {
        case Right(result) =>
          handleResult(result.exitCode, result.stdout, result.stderr)
        case Left(failure) =>
          throw failure
      }
    }
  }

  // Always returns a real, existing config file path - phpstan's `-c` has no "ignore config, use
  // built-in defaults" sentinel the way php-cs-fixer's `--config=-` does, so every branch here ends
  // by writing a temp NEON file rather than ever letting `-c` be omitted. This is the direct
  // structural analogue of the production fix in codacy-php-cs-fixer (commit a6a3c99): never leave
  // config resolution to the underlying tool once more than one file path might land on the command
  // line.
  private[this] def resolveConfig(fullConfig: Option[List[Pattern.Definition]], source: Source.Directory)(implicit
      specification: Tool.Specification
  ): Path = {
    fullConfig match {
      case Some(patterns) =>
        // Codacy pattern selection always wins over any config file present in the repo, matching
        // php-cs-fixer's --rules precedent. phpstan has no "only run these identifiers" flag, so we
        // invert the selection into a blanket ignoreErrors suppression of every identifier NOT
        // selected, analysed at the highest level so the full identifier surface is available to
        // filter from.
        val enabledIds = patterns.map(_.patternId.value).toSet
        val disabledIds = specification.patterns.map(_.patternId.value) -- enabledIds
        FileHelper.createTmpFile(synthesizeNeon(disabledIds), "codacy-phpstan", ".neon")
      case None =>
        // No Codacy pattern selection: look for the repo's own config file ourselves (searching one
        // directory below source root too), instead of leaning on phpstan's own auto-discovery
        // (CWD-only). When found, use it as-is - including whatever `level` it declares - rather
        // than forcing max, since a repo that already tuned its own PHPStan setup should be
        // respected exactly as configured.
        findRepoConfig(source) match {
          case Some(path) => path
          case None =>
            // No repo config file either: synthesize a minimal one rather than omitting -c.
            FileHelper.createTmpFile(synthesizeNeon(Set.empty), "codacy-phpstan", ".neon")
        }
    }
  }

  private[this] def findRepoConfig(source: Source.Directory): Option[Path] = {
    val root = Paths.get(source.path)
    configFilenamesInPriorityOrder.view.flatMap { filename =>
      FileHelper.findConfigurationFile(root, Set(filename), maxDepth = 1)
    }.headOption
  }

  // NEON (Nette Object Notation, YAML-like). Identifiers are simple dotted lower/camelCase strings
  // (e.g. `argument.type`, `deadCode.unreachable`) with no quoting/escaping needs. Uses the
  // multi-line `identifiers:` list form rather than an inline array since the disabled set can be
  // ~1000 entries long - one identifier per line is far more debuggable than a single multi-KB line.
  private[this] def synthesizeNeon(disabledIds: Set[String]): String = {
    val ignoreErrorsBlock =
      if (disabledIds.isEmpty) ""
      else {
        val idLines = disabledIds.toList.sorted.map(id => s"                - $id").mkString(Properties.lineSeparator)
        s"""
           |    ignoreErrors:
           |        -
           |            identifiers:
           |$idLines""".stripMargin
      }

    s"""parameters:
       |    level: max$ignoreErrorsBlock
       |""".stripMargin
  }

  // phpstan's exit code doesn't distinguish "lint errors found" from "tool/config error" (both are
  // 1), so we always attempt to parse stdout as JSON regardless of exit code; a genuinely fatal
  // failure (bad path, invalid NEON) leaves stdout empty, which fails the `totals` check below and
  // is treated as fatal.
  private[this] def handleResult(exitCode: Int, stdout: List[String], stderr: List[String]): List[Result] = {
    val stdoutStr = stdout.mkString(Properties.lineSeparator)

    Try(Json.parse(stdoutStr)).toOption.filter(json => (json \ "totals").toOption.isDefined) match {
      case Some(json) => parseIssues(json)
      case None =>
        val msg =
          s"""
             |phpstan exited with code $exitCode and produced no parseable JSON output
             |stdout: $stdoutStr
             |stderr: ${stderr.mkString(Properties.lineSeparator)}
              """.stripMargin
        throw new Exception(msg)
    }
  }

  // `files` is a JSON object keyed by absolute file path. Messages without an `identifier` can't be
  // mapped to a Codacy pattern and are dropped (identifier is present on essentially every message
  // produced by current phpstan/phpstan; only third-party extensions or legacy code paths might omit it).
  private[this] def parseIssues(json: JsValue): List[Result] = {
    val files = (json \ "files").asOpt[JsObject].getOrElse(JsObject.empty)
    files.fields.flatMap { case (filePath, fileJson) =>
      (fileJson \ "messages").asOpt[List[JsValue]].getOrElse(Nil).flatMap { message =>
        (message \ "identifier").asOpt[String].map { identifier =>
          val text = (message \ "message").as[String]
          val line = (message \ "line").asOpt[Int].getOrElse(1)
          Result.Issue(Source.File(filePath), Result.Message(text), Pattern.Id(identifier), Source.Line(line))
        }
      }
    }.toList
  }
}
