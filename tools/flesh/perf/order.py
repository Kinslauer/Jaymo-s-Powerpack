#!/usr/bin/env python3
"""The order the versions are played in on one machine: each round has all three, every next round begins with another and every
second one runs backwards, so a machine that slows down as it goes is no one's loss. Usage: order.py <rounds> <machine>"""
import sys

rounds, machine = int(sys.argv[1]), int(sys.argv[2])
sides = ["old", "base", "new"]
for i in range(rounds):
    turn = (i + machine) % 3
    one = sides[turn:] + sides[:turn]
    print(" ".join(one if i % 2 == 0 else one[::-1]), end=" ")
