#!/bin/bash
# low.sh CMD...: runs it at the lowest priority, so the server never feels it
exec nice -n 19 ionice -c 3 "$@"
