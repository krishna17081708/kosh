#!/bin/sh
# Runs ONCE, when the MySQL container starts with an empty data volume (docker-entrypoint-initdb.d).
# Two users instead of one (least privilege, security finding #3):
#   kosh_migrator  owns the schema: Flyway uses it at startup to create and change tables.
#   kosh_app       is what the running app uses: it can read and write ROWS, but cannot create, alter or drop tables,
#                  so a bug or an injection in the app can't change the schema or drop the ledger.
# Passwords come from the environment (.env); use letters and digits only, because they are placed inside SQL quotes.
set -eu
# Plain mysql client (not the image's docker_process_sql helper): works whether the file is sourced or executed.
mysql --protocol=socket -uroot -p"${MYSQL_ROOT_PASSWORD}" mysql <<EOSQL
CREATE USER 'kosh_migrator'@'%' IDENTIFIED BY '${KOSH_MIGRATOR_PASSWORD}';
GRANT ALL PRIVILEGES ON \`${MYSQL_DATABASE}\`.* TO 'kosh_migrator'@'%';
CREATE USER 'kosh_app'@'%' IDENTIFIED BY '${KOSH_APP_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE ON \`${MYSQL_DATABASE}\`.* TO 'kosh_app'@'%';
FLUSH PRIVILEGES;
EOSQL
