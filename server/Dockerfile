# SPDX-License-Identifier: GPL-3.0-or-later
# Copyright 2026 汐見未央 (ShiomiMio). Part of HomeTint (see LICENSE).
#
# The HomeTint community server in a container (docs/SELF_HOSTING.md). Build from the repository's root:
#   docker build -f server/Dockerfile -t hometint-community .
# Run with the configuration in /config/community.properties and the data in /data (dataDir=/data):
#   docker run -d --name hometint-community -p 127.0.0.1:8787:8787 \
#     -v /etc/hometint:/config:ro -v /srv/hometint-community:/data \
#     -e HOMETINT_GITHUB_SECRET=... hometint-community
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY . .
# (The server and the format it checks only: no Android SDK in the image.)
RUN chmod +x gradlew && ./gradlew --no-daemon -Phometint.serverOnly=true :server:serverJar

FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 --home-dir /data --shell /usr/sbin/nologin hometint \
    && mkdir -p /data /config /opt/hometint && chown hometint:hometint /data
COPY --from=build /src/server/build/libs/hometint-community.jar /opt/hometint/hometint-community.jar
USER hometint
WORKDIR /data
VOLUME /data
EXPOSE 8787
ENTRYPOINT ["java", "-Xmx512m", "-XX:+UseSerialGC", "-XX:+ExitOnOutOfMemoryError", "-jar", "/opt/hometint/hometint-community.jar", "--config", "/config/community.properties"]
