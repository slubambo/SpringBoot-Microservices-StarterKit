#!/usr/bin/env bash
# Succeeds when the service in this container reports that it is healthy.
# Uses only bash, because the Java runtime image has no curl or wget.
exec 3<>"/dev/tcp/127.0.0.1/${SERVER_PORT}" || exit 1
printf 'GET /actuator/health HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' >&3
grep -q '"status":"UP"' <&3
