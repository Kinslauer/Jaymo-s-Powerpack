cd /home/user/Jaymo-s-Powerpack
JAVA_HOME=/opt/jdk25 timeout 300 sh ./gradlew runGametest > /tmp/gt.txt 2>&1; grep -A2 "error:" /tmp/gt.txt | head -20; grep "required tests\|FAILED\|OutOfMem" build/gametest/logs/latest.log | cut -c1-600 | head
