FROM sbtscala/scala-sbt:eclipse-temurin-alpine-25.0.3_9_1.12.13_3.8.4 AS doc-generator

WORKDIR /app

# git isn't guaranteed to be preinstalled on this base image - install defensively (a no-op if
# already present).
RUN apk add --no-cache git

COPY build.sbt .
COPY composer.json .
COPY docs /docs
COPY project project
COPY doc-generator doc-generator

# PHPStan's own source is closed-source (phpstan-src); the canonical identifier catalog this doc
# generator reads from lives in the phpstan/phpstan *distribution* repo's website/errors directory.
# Pinned to the same version as composer.json's phpstan/phpstan requirement so the generated docs
# never drift from the phpstan.phar binary actually shipped in the final image.
RUN git clone --depth 1 --branch 2.2.6 https://github.com/phpstan/phpstan.git /phpstan-errors-src

RUN sbt 'doc-generator/runMain codacy.phpstan.docsgen.GeneratorMain'

FROM sbtscala/scala-sbt:graalvm-ce-22.3.3-b1-java17_1.12.11_3.8.4 AS builder

WORKDIR /app

COPY build.sbt .
COPY project project
COPY src src

RUN --mount=type=cache,target=/root/.cache/coursier \
    sbt nativeImage

FROM php:8.5-cli

WORKDIR /app

# Set environment variables
ENV COMPOSER_HOME=/app/.composer
ENV COMPOSER_ALLOW_SUPERUSER=1
ENV PATH=${COMPOSER_HOME}/vendor/bin:${PATH}

# Update package manager and install necessary packages
RUN apt-get update && apt-get install -y --no-install-recommends \
    curl \
    unzip \
    zlib1g \
    && apt-get clean \
    && rm -rf /var/lib/apt/lists/*

# Install Composer and packages
RUN curl -sS https://getcomposer.org/installer | php
COPY composer.* ${COMPOSER_HOME}
RUN php composer.phar global install

# Cleanup and miscellaneous
RUN rm -rf /tmp/* && \
    useradd -m -u 2004 docker

# Copy codacy-phpstan and docs
COPY --chown=docker:docker --from=builder /app/target/native-image/codacy-phpstan bin/codacy-phpstan
COPY --chown=docker:docker --from=doc-generator /docs/ /docs/
COPY --chown=docker:docker --from=doc-generator app/docs/ /docs/

WORKDIR /src

USER docker
ENTRYPOINT ["/app/bin/codacy-phpstan"]
