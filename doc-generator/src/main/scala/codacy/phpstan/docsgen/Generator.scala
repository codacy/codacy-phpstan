package codacy.phpstan.docsgen

import better.files.File
import com.codacy.plugins.api.results.{Pattern, Result, Tool}
import play.api.libs.json.{Json, Writes}

/** Generates docs/patterns.json and docs/description/ files from PHPStan's own
  * `website/errors` markdown identifier catalog (git-cloned into /phpstan-errors-src at Docker build
  * time, see Dockerfile). Every one of the ~1100 documented error identifiers becomes its own
  * independently toggleable Codacy pattern - there's no curated "recommended subset" the way
  * php-cs-fixer's @PSR12 acts as a sensible default (PHPStan doesn't have an official "recommended
  * identifiers" list, and unlike php-cs-fixer's mostly-stylistic fixers, PHPStan identifiers
  * represent genuine type-safety/logic bugs), so all patterns default to enabled - the real
  * adoption gate is the tool's own `isDefault = false` at the codacy-tools registration level.
  */
class Generator {

  private[this] val toolName = Tool.Name("phpstan")
  private[this] val toolVersion = Option(Tool.Version(VersionsHelper.phpStan))

  val docsDir: File = File("./docs")
  val patternsFile: File = docsDir / "patterns.json"
  val descriptionsDir: File = docsDir / "description"
  val descriptionFile: File = descriptionsDir / "description.json"
  // Overridable via -Dphpstan.errorsSrcDir for local testing against an already-cloned phpstan repo;
  // defaults to where the Dockerfile's git-clone step places it.
  val errorsDir: File = File(sys.props.getOrElse("phpstan.errorsSrcDir", "/phpstan-errors-src")) / "website" / "errors"

  def run(): Unit = {
    docsDir.createDirectories()
    descriptionsDir.createDirectories()

    val docs = ErrorDocsParser.parseAll(errorsDir)
    require(docs.nonEmpty, s"No error identifier docs parsed from $errorsDir - doc-generator misconfigured")

    val specifications = docs.map(toSpecification).toSet
    val descriptions = docs.map(toDescription).sortBy(_.patternId.value)

    writeAsJsonToFile(Tool.Specification(toolName, toolVersion, specifications), patternsFile)
    writeAsJsonToFile(descriptions, descriptionFile)

    docs.foreach { doc =>
      (descriptionsDir / s"${doc.identifier}.md").overwrite(doc.body)
    }
  }

  private[this] def toSpecification(doc: ErrorDoc): Pattern.Specification = {
    Pattern.Specification(patternId = Pattern.Id(doc.identifier),
                          level = levelFor(doc),
                          category = categoryFor(doc),
                          subcategory = None,
                          parameters = Set.empty,
                          enabled = true
    )
  }

  private[this] def toDescription(doc: ErrorDoc): Pattern.Description = {
    Pattern.Description(patternId = Pattern.Id(doc.identifier),
                        title = Pattern.Title(truncateTitle(doc.shortDescription)),
                        description = Some(Pattern.DescriptionText(doc.shortDescription)),
                        timeToFix = None
    )
  }

  // Errors PHPStan itself calls out as unable to be ignored (autoloading issues, parse errors,
  // parent class not found, etc.) are the most severe category it reports - map those to Err,
  // everything else (the vast majority, including all genuinely-ignorable type-safety findings) to
  // Warn.
  private[this] def levelFor(doc: ErrorDoc): Result.Level.Value =
    if (!doc.ignorable) Result.Level.Err else Result.Level.Warn

  // Identifiers aren't namespaced by category the way php-cs-fixer's fixers are namespaced by
  // directory, so this is a best-effort keyword heuristic over the identifier string itself rather
  // than a lookup table - deadCode.* /"unused" identifiers are unused-code findings, "deprecated"
  // identifiers are forward-compatibility risk rather than a live bug, everything else defaults to
  // ErrorProne (the bulk of PHPStan's actual value: real type-safety/logic bugs).
  private[this] def categoryFor(doc: ErrorDoc): Pattern.Category.Value = {
    val id = doc.identifier.toLowerCase
    if (id.contains("unused") || id.contains("deadcode")) Pattern.Category.UnusedCode
    else if (id.contains("deprecated")) Pattern.Category.Compatibility
    else Pattern.Category.ErrorProne
  }

  // Codacy caps pattern titles at 255 chars (codacy-php-cs-fixer's own doc-generator hit this on a
  // handful of fixers with paragraph-length summaries) - all real shortDescriptions observed are
  // well under this, but keep the guard for future PHPStan releases' new identifiers.
  private[this] val maxTitleLength = 255

  private[this] def truncateTitle(s: String): String = {
    if (s.length <= maxTitleLength) s else s.take(maxTitleLength - 1).trim + "…"
  }

  private[this] def writeAsJsonToFile[A: Writes](a: A, file: File): File = {
    file.overwrite(Json.prettyPrint(Json.toJson(a)))
  }
}
