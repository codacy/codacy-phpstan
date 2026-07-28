package codacy.phpstan.docsgen

import better.files.File

case class ErrorDoc(identifier: String, shortDescription: String, ignorable: Boolean, body: String)

/** Parses PHPStan's own `website/errors` markdown catalog (git-cloned at Docker build time, see
  * Generator.scala) into the identifier metadata patterns.json/description.json are built from.
  * There's no runtime introspection command (no `phpstan list-rules` equivalent) - this catalog,
  * one markdown file per error identifier with a small fixed-shape YAML frontmatter block, is the
  * only machine-readable source of truth PHPStan itself publishes for the ~1100 identifiers it can
  * report. The frontmatter is simple enough (3 fixed keys, no nesting) that a full YAML parser isn't
  * worth pulling in as a dependency - a line-based parser handles it precisely.
  */
object ErrorDocsParser {

  private[this] val titleRegex = """^title: "(.*)"$""".r
  private[this] val shortDescRegex = """^shortDescription: "(.*)"$""".r
  private[this] val ignorableRegex = """^ignorable: (true|false)$""".r

  def parseAll(errorsDir: File): List[ErrorDoc] = {
    errorsDir.glob("*.md").toList.flatMap(parseFile)
  }

  private[this] def parseFile(file: File): Option[ErrorDoc] = {
    val lines = file.lines.toList

    // Every identifier doc starts with a `---` frontmatter delimiter; the one non-identifier file
    // in this directory (CLAUDE.md, documentation about the documentation) doesn't, and is
    // correctly skipped by this check.
    if (lines.headOption.contains("---")) {
      val closeIdx = lines.drop(1).indexOf("---") + 1
      val frontmatter = lines.slice(1, closeIdx)
      val body = lines.drop(closeIdx + 1).mkString("\n").trim

      for {
        title <- frontmatter.collectFirst { case titleRegex(t) => unescape(t) }
        shortDescription <- frontmatter.collectFirst { case shortDescRegex(d) => unescape(d) }
        ignorable <- frontmatter.collectFirst { case ignorableRegex(b) => b.toBoolean }
      } yield ErrorDoc(title, shortDescription, ignorable, body)
    } else {
      None
    }
  }

  // A handful of shortDescriptions contain an escaped double-quote (e.g. a class constant literally
  // named "class"); unescape it back to a plain quote for the description text we store.
  private[this] def unescape(s: String): String = s.replace("\\\"", "\"")
}
