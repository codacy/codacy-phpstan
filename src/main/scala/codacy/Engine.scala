package codacy

import codacy.phpstan.PhpStan
import com.codacy.tools.scala.seed.DockerEngine

object Engine extends DockerEngine(PhpStan)()
