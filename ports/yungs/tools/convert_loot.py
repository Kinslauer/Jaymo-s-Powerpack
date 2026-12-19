import json,glob,sys
def num(v):
    if isinstance(v,float) and v.is_integer(): return int(v)
    if isinstance(v,dict): return {k:num(x) for k,x in v.items()}
    if isinstance(v,list): return [num(x) for x in v]
    return v
def cond(c):
    c=dict(c); c['type']=c.pop('condition'); return conv(c)
def conds(cs):
    cs=[cond(c) for c in cs]
    return cs[0] if len(cs)==1 else {'type':'minecraft:all_of','terms':cs}
def func(f):
    f=dict(f); t=f.pop('function')
    comps=f.get('components')
    if t=='minecraft:set_components' and isinstance(comps,dict) and set(comps)<={'potion_contents','minecraft:potion_contents'} and isinstance(list(comps.values())[0],str):
        out={'type':'minecraft:set_potion','id':list(comps.values())[0]}
        if 'conditions' in f: out['condition']=conds(f['conditions'])
        return out
    out={'type':t}; out.update(f)
    return conv(out)
def conv(o):
    if isinstance(o,list): return [conv(x) for x in o]
    if not isinstance(o,dict): return o
    r={}
    for k,v in o.items():
        if k=='functions':
            fs=[func(x) for x in v]
            if fs: r['modifier']=fs[0] if len(fs)==1 else fs
        elif k=='conditions' and isinstance(v,list):
            if v: r['condition']=conds(v)
        else: r[k]=conv(v)
    return r
for p in sys.argv[1:]:
    d=json.load(open(p)); n=num(conv(d))
    if n!=d:
        json.dump(n,open(p,'w'),indent=2); open(p,'a').write('\n'); print('converted',p)
