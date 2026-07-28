# Codacy PHPStan

This is the docker engine we use at Codacy to have [PHPStan](https://phpstan.org/) support.
You can also create a docker to integrate the tool and language of your choice!
See the [codacy-engine-scala-seed](https://github.com/codacy/codacy-engine-scala-seed) repository for more information.

## Usage

You can create the docker by doing:

```bash
docker build -t codacy-phpstan .
```

The docker is ran with the following command:

```bash
docker run -it -v $srcDir:/src <DOCKER_NAME>:<DOCKER_VERSION>
```

## Test

We use the [codacy-plugins-test](https://github.com/codacy/codacy-plugins-test) to test our external tools integration.
You can follow the instructions there to make sure your tool is working as expected.

## Generating the documentation

Requires `git` to fetch PHPStan's own error-identifier catalog, and `sbt` to generate the final docs:

```bash
git clone --depth 1 --branch <version matching composer.json> https://github.com/phpstan/phpstan.git /tmp/phpstan-errors-src
sbt -Dphpstan.errorsSrcDir=/tmp/phpstan-errors-src "doc-generator/runMain codacy.phpstan.docsgen.GeneratorMain"
```

This will create/update `docs/patterns.json`, `docs/description/description.json`, and one markdown
file per error identifier under `docs/description/`.

Unlike `codacy-php-cs-fixer`, PHPStan has no CLI command to enumerate its own rules/checks
(no `phpstan list-rules` equivalent) — the doc generator instead reads the canonical identifier
catalog PHPStan itself publishes at `website/errors/*.md` in its distribution repository
(`phpstan/phpstan` on GitHub, not `phpstan/phpstan-src` which is closed-source since PHPStan 1.11).

## Configuration file

PHPStan can be configured by adding a `phpstan.neon` (or one of the other 5 filenames PHPStan itself
recognizes: `.phpstan.neon`, `.phpstan.neon.dist`, `phpstan.neon.dist`, `.phpstan.dist.neon`,
`phpstan.dist.neon`) file to the source code. When Codacy's pattern configuration overrides this
(i.e. specific patterns are selected in the UI), the wrapper ignores the repository's config file and
instead runs at PHPStan's highest level (`max`), suppressing every error identifier that isn't
selected via a synthesized `ignoreErrors` configuration.

## What is Codacy?

[Codacy](https://www.codacy.com/) is an Automated Code Review Tool that monitors your technical debt, helps you improve your code quality, teaches best practices to your developers, and helps you save time in Code Reviews.

### Among Codacy's features

- Identify new Static Analysis issues
- Commit and Pull Request Analysis with GitHub, BitBucket/Stash, GitLab (and also direct git repositories)
- Auto-comments on Commits and Pull Requests
- Integrations with Slack, HipChat, Jira, YouTrack
- Track issues in Code Style, Security, Error Proneness, Performance, Unused Code and other categories

Codacy also helps keep track of Code Coverage, Code Duplication, and Code Complexity.

Codacy supports PHP, Python, Ruby, Java, JavaScript, and Scala, among others.

### Free for Open Source

Codacy is free for Open Source projects.
