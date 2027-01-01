"""Starts the game the way a launcher does (offline name, the crew's own server only)."""
import hashlib, os, sys, uuid
import minecraft_launcher_lib as m
home, name, port, java, version, mb = sys.argv[1:]
u = bytearray(hashlib.md5(("OfflinePlayer:" + name).encode()).digest())
u[6], u[8] = u[6] & 15 | 48, u[8] & 63 | 128
game = home + "/game"
a = m.command.get_minecraft_command(version, home + "/mc", dict(username=name, uuid=str(uuid.UUID(bytes=bytes(u))), token="0",
    executablePath=java, gameDirectory=game, customResolution=True, resolutionWidth="1280", resolutionHeight="720",
    jvmArguments=["-Xms1G", f"-Xmx{mb}M", "-Dnightcrew.port=" + port]))
os.chdir(game)
os.execv(a[0], a)
