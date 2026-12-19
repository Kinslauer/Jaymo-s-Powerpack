import os
import sys, re, json, numpy as np
base = sys.argv[1]
arr = np.load(base + '.npy'); states = json.load(open(base + '.states.json'))
src = open(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'fall_hall', 'built.py')).read()
NAT = eval(re.search(r"NAT = (re\.compile\(r'.*?'\))", src).group(1))
EXTRA = re.compile(r'^minecraft:(.*terracotta|snow_block|dead_bush|seagrass|lilac|peony|rose_bush|sunflower|bamboo|.*bush|pink_petals|.*_leaves|grass|cherry_log|pale_oak_log|mangrove_roots|muddy_mangrove_roots|mangrove_propagule|moss_carpet|.*coral_fan|.*coral)$')
nat = np.array([bool(NAT.match(s.split('[')[0]) or EXTRA.match(s.split('[')[0])) for s in states])
np.save(base + '.built.npy', ~nat[arr])
