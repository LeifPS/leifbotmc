#!/usr/bin/env python3
"""Startet einen lokalen Testserver und lässt LeifBot gegen einen anderen Bot kämpfen.
Aufruf: arena.py <gegner> [kämpfe] [arenen] [tunings.json]
Umgebung: LEIFBOT_BASE (Server mit Fabric 26.2), LEIFBOT_MODS (Gegner-Mods), LEIFBOT_JAVA (JDK 25)."""
import json, os, shutil, subprocess, sys, collections, math
BASE = os.environ.get('LEIFBOT_BASE', '/home/claude/arena')
MODS = os.environ.get('LEIFBOT_MODS', '/home/claude/dl/opp')
JAVA = os.environ.get('LEIFBOT_JAVA', '/home/claude/jdk25') + '/bin/java'
HERE = os.path.dirname(os.path.abspath(__file__))

def wilson(w, n, z=1.96):
    if not n: return (0, 0)
    p = w / n; d = 1 + z*z/n; c = p + z*z/(2*n); s = z*math.sqrt(p*(1-p)/n + z*z/(4*n*n))
    return ((c-s)/d, (c+s)/d)

def main():
    name = sys.argv[1]; fights = int(sys.argv[2]) if len(sys.argv) > 2 else 40
    arenas = int(sys.argv[3]) if len(sys.argv) > 3 else 16
    opp = json.load(open(f'{HERE}/opponents.json'))[name]
    base, java, jar = BASE, JAVA, HERE + '/../build/libs/leifbot-1.0.0.jar'
    if opp.pop('mc', '26.2') == '1.21.11':
        base = os.environ.get('LEIFBOT_BASE121', '/home/claude/arena121'); jar = os.environ.get('LEIFBOT_JAR121', '/home/claude/lb121/build/libs/leifbot-mc1.21.11-1.0.0.jar')
    tag = os.environ.get('TAG', name)
    d = f'/tmp/leifbot-arena/{tag}'
    shutil.rmtree(d, ignore_errors=True); os.makedirs(d + '/mods')
    for f in ('libraries', 'versions', '.fabric'): os.symlink(f'{base}/{f}', f'{d}/{f}') if os.path.exists(f'{base}/{f}') else None
    for f in ('server.jar', 'fabric-server.jar', 'eula.txt'): shutil.copy(f'{base}/{f}', d)
    port = 26000 + sum(map(ord, tag)) % 900
    props = [l for l in open(BASE + '/server.properties') if not l.startswith(('server-port', 'enable-rcon', 'max-players', 'motd', 'management'))]
    open(d + '/server.properties', 'w').write(''.join(props) + f'\nserver-port={port}\nenable-rcon=false\nmax-players=400\nfunction-permission-level=4\n')
    for f in os.listdir(base + '/mods'):
        if f.startswith('fabric-api'): shutil.copy(f'{base}/mods/{f}', d + '/mods')
    shutil.copy(jar, d + '/mods')
    for m in opp.pop('mods', []): shutil.copy(m if m.startswith('/') else f'{MODS}/{m}', d + '/mods')
    dps = opp.pop('datapacks', [])
    if dps:
        os.makedirs(d + '/world/datapacks')
        for m in dps: shutil.copy(f'{MODS}/{m}', d + '/world/datapacks')
    for f, t in opp.pop('files', {}).items():
        os.makedirs(os.path.dirname(f'{d}/{f}'), exist_ok=True); shutil.copy(f'{HERE}/{t}', f'{d}/{f}')
    opp['setup'] = ['gamerule spawn_mobs false', 'gamerule natural_health_regeneration false', 'gamerule advance_time false', 'gamerule advance_weather false'] + opp.get('setup', [])
    opp.update(label=name, fights=fights, arenas=opp.get("arenas", arenas), out=d + '/results.csv')
    if os.environ.get('DELAY'): opp['delay'] = int(os.environ['DELAY']); opp['noise'] = float(os.environ['NOISE'])
    if os.environ.get('CONTROL'): opp['control'] = True
    if len(sys.argv) > 4: opp['tunings'] = json.load(open(sys.argv[4]))
    json.dump(opp, open(d + '/arena.json', 'w'))
    with open(d + '/out.log', 'w') as log:
        subprocess.run([JAVA, '-Xmx2500M', f'-Dleifbot.arena={d}/arena.json', '-jar', 'fabric-server.jar', 'nogui'], cwd=d, stdout=log, stderr=log, stdin=subprocess.DEVNULL, timeout=int(os.environ.get('LIMIT', '3400')))
    rows = [l.strip().split(',') for l in open(d + '/results.csv')]
    by = collections.defaultdict(list)
    for r in rows: by[r[1]].append(r)
    for t, R in sorted(by.items(), key=lambda x: int(x[0])):
        n = len(R); w = sum(r[2] == 'win' for r in R); dr = sum(r[2] == 'draw' for r in R); lo, hi = wilson(w, n)
        m = lambda i: sum(float(r[i]) for r in R) / n
        print(f'{name} #{t}: {w}/{n} Siege = {100*w/n:.1f}% [{100*lo:.0f}-{100*hi:.0f}], {dr} U | Schaden {m(6):.1f} aus / {m(7):.1f} ein | Dauer {m(3)/20:.0f}s | Schläge {m(8):.1f}, Treffer {m(9):.1f}, Krits {m(10):.1f}')
    print(*[l.strip() for l in open(d + '/out.log') if 'ARENA' in l and ('ENDE' in l or 'fehlt' in l)][-4:], sep='\n')
main()
