# syntax=docker/dockerfile:1.7
#
# Imagen autocontenida de migraciones de base de datos (Liquibase).
# El contexto de build es la RAÍZ del repositorio:
#   docker build -f db-migrations/Dockerfile -t bir-app-db-migrations .
#
# Empaqueta todos los changelogs SQL dentro de la imagen para que los despliegues
# en producción (docker/docker-compose.yml) no dependan de clonar ni montar el
# código fuente en el servidor de destino.

FROM liquibase/liquibase:4.31

WORKDIR /liquibase

COPY --chown=liquibase:liquibase db-migrations/src/main/resources/db/changelog /liquibase/changelog

ENV LIQUIBASE_COMMAND_CHANGELOG_FILE=changelog/db.changelog-master.xml
ENV LIQUIBASE_COMMAND_CONTEXT_FILTER=seed

CMD ["update"]
