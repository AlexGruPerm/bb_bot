#!/bin/sh

echo "Get java version:"
java --version

echo "Is service up..."
ping -c 4 postgres_db || exit 1

echo "Run application..."
exec java -Xmx512m -jar /app/trade_bot.jar control.conf
