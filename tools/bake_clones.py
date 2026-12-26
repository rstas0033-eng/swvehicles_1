"""Чинит pivot'ы .bbmodel, запекает клонов и DC-15S в .bin, пишет анимации. Запуск из корня проекта: python3 tools/bake_clones.py"""
import json, base64, io, struct, glob, os, math
import numpy as np
from PIL import Image

SRC, FIX = 'tools/models/', 'tools/models/fixed/'
RES = 'src/main/resources/assets/swvehicles/'
NAMES = ['yvan', 'ahsur', 'pyron', 'devris']

# новые pivot'ы: только кости без собственного поворота, поэтому геометрия не смещается
PIVOTS = {'rightforearm': [6.1, 18.1, 0], 'leftforearm': [-6.1, 18.1, 0],
          'lowerrightleg': [1.9, 6.25, 0], 'lowerleftleg': [-1.9, 6.25, 0],
          'right_kama_leg': [1.9, 12, 0], 'left_kama_leg': [-1.9, 12, 0],
          'Pauldron': [0, 24, 0], 'Arc_ArmGear': [-6.1, 18.1, 0], 'bone': [-6.1, 16, 0]}

def rot(deg):
    x, y, z = np.radians(deg)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    return (np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]) @ np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]])
            @ np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]]))

def quads(cube, uvw, uvh):
    a, b = np.array(cube['from'], float), np.array(cube['to'], float)
    g = cube.get('inflate', 0); a -= g; b += g
    (x0, y0, z0), (x1, y1, z1) = a, b
    # углы грани, если смотреть снаружи: лево-верх, право-верх, право-низ, лево-низ
    F = {'north': ([(x1,y1,z0),(x0,y1,z0),(x0,y0,z0),(x1,y0,z0)], (0,0,-1)),
         'south': ([(x0,y1,z1),(x1,y1,z1),(x1,y0,z1),(x0,y0,z1)], (0,0,1)),
         'east':  ([(x1,y1,z1),(x1,y1,z0),(x1,y0,z0),(x1,y0,z1)], (1,0,0)),
         'west':  ([(x0,y1,z0),(x0,y1,z1),(x0,y0,z1),(x0,y0,z0)], (-1,0,0)),
         'up':    ([(x0,y1,z0),(x1,y1,z0),(x1,y1,z1),(x0,y1,z1)], (0,1,0)),
         'down':  ([(x0,y0,z1),(x1,y0,z1),(x1,y0,z0),(x0,y0,z0)], (0,-1,0))}
    R = rot(cube.get('rotation', [0, 0, 0])); o = np.array(cube.get('origin', [0, 0, 0]), float)
    for name, face in cube['faces'].items():
        if face.get('texture') is None: continue
        pts, n = F[name]
        u0, v0, u1, v1 = face['uv']
        uv = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
        k = face.get('rotation', 0) // 90
        uv = uv[-k:] + uv[:-k] if k else uv
        verts = [(*(R @ (np.array(p) - o) + o), t[0] / uvw, t[1] / uvh) for p, t in zip(pts, uv)]
        yield [c for v in verts for c in v] + list(R @ np.array(n))

def load(path, fix):
    d = json.load(open(path))
    groups = {g['uuid']: g for g in d.get('groups', [])}
    els = {e['uuid']: e for e in d['elements']}
    t = d['textures'][0]
    uvw, uvh = t.get('uv_width') or d['resolution']['width'], t.get('uv_height') or d['resolution']['height']
    bones = []  # [name, parent, pivot, rot, quads]
    def walk(node, parent):
        g = groups.get(node['uuid'], {})
        name = node.get('name') or g.get('name')
        if fix and name in PIVOTS:
            assert not any(g.get('rotation', node.get('rotation', [0, 0, 0]))), name
            (g if g else node)['origin'] = PIVOTS[name]
        me = len(bones)
        bones.append([name, parent, list(g.get('origin') or node.get('origin') or [0, 0, 0]),
                      list(g.get('rotation') or node.get('rotation') or [0, 0, 0]), []])
        for c in node.get('children', []):
            if isinstance(c, dict): walk(c, me)
            elif els[c].get('type', 'cube') == 'cube': bones[me][4] += list(quads(els[c], uvw, uvh))
    for n in d['outliner']:
        if isinstance(n, dict): walk(n, -1)
        elif els[n].get('type', 'cube') == 'cube':
            bones.append(['root_' + n[:6], -1, [0, 0, 0], [0, 0, 0], list(quads(els[n], uvw, uvh))])
    png = base64.b64decode(t['source'].split(',')[1])
    return d, bones, png

def gun_bones(bones, gun):
    """Бластер вкладывается в правое предплечье, ствол вдоль руки."""
    hand = next(i for i, b in enumerate(bones) if b[0] == 'rightforearm')
    R = rot([-90, 0, 0])
    grip, palm = np.array([0.0, 14.5, -0.5]), np.array([6.1, 12.6, -0.3])
    gun[0][3] = [0, 0, 0]  # корневой поворот модели рассчитан на Bedrock-attachable, здесь он не нужен
    out = []
    for name, parent, pivot, r, qs in gun:
        M = [np.eye(4)]
        def chain(i):
            n, p, pv, rr, _ = gun[i]
            m = np.eye(4); m[:3, :3] = rot(rr); m[:3, 3] = np.array(pv) - rot(rr) @ pv
            return chain(p) @ m if p >= 0 else m
        out.append((qs, chain(len(out))))
    all_q = []
    for qs, m in out:
        for q in qs:
            v = np.array(q[:20]).reshape(4, 5)
            p = v[:, :3] @ m[:3, :3].T + m[:3, 3]
            v[:, :3] = (p - grip) @ R.T + palm
            all_q.append(list(v.ravel()) + list(R @ m[:3, :3] @ q[20:]))
    bones.append(['gun', hand, [6.1, 12.6, 0], [0, 0, 0], all_q])

def write(name, bones):
    with open(RES + f'models/{name}.bin', 'wb') as f:
        f.write(struct.pack('>i', len(bones)))
        for n, parent, pivot, r, qs in bones:
            b = n.encode()
            f.write(struct.pack('>H', len(b)) + b + struct.pack('>i3f3fi', parent, *pivot, *r, len(qs)))
            for q in qs: f.write(struct.pack('>23f', *q))

# ---------- анимации (углы в системе Java-рендера; +X у руки/ноги = вперёд) ----------
def frames(seq, sign):
    return {f'{t}': [round(c * s, 3) for c, s in zip(v, sign)] for t, v in seq}

def anim(length, loop, bones):
    out = {}
    for bone, tracks in bones.items():
        out[bone] = {}
        if 'r' in tracks: out[bone]['rotation'] = frames(tracks['r'], (-1, -1, 1))
        if 'p' in tracks: out[bone]['position'] = frames(tracks['p'], (-1, 1, 1))
    return {'animation_length': length, 'loop': loop, 'bones': out}

def still(**kw):
    return {b: {k: [(0, v)] for k, v in t.items()} for b, t in kw.items()}

def cycle(length, fn, n=16):
    return [(round(length * i / n, 3), fn(2 * math.pi * i / n)) for i in range(n + 1)]

def gait(length, leg, knee, arm, lean, bob):
    b = {}
    for side, ph in (('right', 0), ('left', math.pi)):
        b[side + 'Leg'] = {'r': cycle(length, lambda a: [leg * math.sin(a + ph), 0, 0])}
        b['lower' + side + 'leg'] = {'r': cycle(length, lambda a: [-knee * max(0, math.cos(a + ph)), 0, 0])}
        b[side + 'Arm'] = {'r': cycle(length, lambda a: [-arm * math.sin(a + ph), 0, 0])}
        b[side + 'forearm'] = {'r': [(0, [20 + arm * 0.6, 0, 0])]}
    b['waist'] = {'r': cycle(length, lambda a: [-lean, 4 * math.sin(a), 0]),
                  'p': cycle(length, lambda a: [0, bob * abs(math.cos(a)), 0])}
    return anim(length, True, b)

ANIMS = {
    'idle': anim(4, True, {
        'body': {'r': cycle(4, lambda a: [1.2 * math.sin(a), 0, 0])},
        'rightArm': {'r': cycle(4, lambda a: [8 + 1.5 * math.sin(a), 0, 3])},
        'rightforearm': {'r': [(0, [28, 0, 0])]},
        'leftArm': {'r': cycle(4, lambda a: [1.5 * math.sin(a), 0, -3])},
        'head': {'r': [(0, [0, 0, 0]), (1, [0, 22, 0]), (1.6, [0, 22, 0]), (2.8, [0, -22, 0]), (3.4, [0, -22, 0]), (4, [0, 0, 0])]}}),
    'walk': gait(1.0, 32, 45, 18, 3, 0.6),
    'run': gait(0.66, 52, 75, 38, 14, 1.4),
    'aim': anim(1, True, still(
        rightArm={'r': [72, 8, 0]}, rightforearm={'r': [18, 0, 0]},
        leftArm={'r': [58, -38, 0]}, leftforearm={'r': [38, 0, 0]}, body={'r': [-4, -6, 0]})),
    'fire': anim(0.2, False, {
        'rightArm': {'r': [(0, [0, 0, 0]), (0.05, [9, 0, 0]), (0.2, [0, 0, 0])], 'p': [(0, [0, 0, 0]), (0.05, [0, 0, 1]), (0.2, [0, 0, 0])]},
        'leftArm': {'r': [(0, [0, 0, 0]), (0.05, [6, 0, 0]), (0.2, [0, 0, 0])]},
        'body': {'r': [(0, [0, 0, 0]), (0.05, [3, 0, 0]), (0.2, [0, 0, 0])]}}),
    'reload': anim(1.6, False, {
        'rightArm': {'r': [(0, [72, 8, 0]), (0.3, [35, 0, 0]), (1.3, [35, 0, 0]), (1.6, [72, 8, 0])]},
        'rightforearm': {'r': [(0, [18, 0, 0]), (0.3, [65, 0, 0]), (1.3, [65, 0, 0]), (1.6, [18, 0, 0])]},
        'leftArm': {'r': [(0, [58, -38, 0]), (0.45, [-5, -5, -12]), (0.8, [40, -42, 0]), (0.95, [52, -42, 0]), (1.6, [58, -38, 0])]},
        'leftforearm': {'r': [(0, [38, 0, 0]), (0.45, [30, 0, 0]), (0.8, [75, 0, 0]), (1.3, [60, 0, 0]), (1.6, [38, 0, 0])]},
        'head': {'r': [(0, [0, 0, 0]), (0.4, [-20, -12, 0]), (1.2, [-20, -12, 0]), (1.6, [0, 0, 0])]}}),
    'kneel': anim(1, True, still(
        waist={'p': [0, -5.6, 0]}, rightLeg={'r': [0, 0, 0]}, lowerrightleg={'r': [-95, 0, 0]},
        leftLeg={'r': [88, 0, 0]}, lowerleftleg={'r': [-88, 0, 0]})),
    'sit': anim(1, True, still(
        rightLeg={'r': [85, -8, 0]}, leftLeg={'r': [85, 8, 0]}, lowerrightleg={'r': [-80, 0, 0]}, lowerleftleg={'r': [-80, 0, 0]},
        rightArm={'r': [32, 0, 0]}, rightforearm={'r': [45, 0, 0]}, leftArm={'r': [32, 0, 0]}, leftforearm={'r': [35, 0, 0]})),
    'wounded': anim(1.4, True, {
        'waist': {'r': cycle(1.4, lambda a: [-16, 0, 4 * math.sin(a)])},
        'leftArm': {'r': [(0, [38, -55, 0])]}, 'leftforearm': {'r': [(0, [70, 0, 0])]},
        'head': {'r': cycle(1.4, lambda a: [-10 + 4 * math.sin(a), 0, 0])}}),
    'salute': anim(1.8, False, {
        'leftArm': {'r': [(0, [0, 0, 0]), (0.35, [95, -20, -20]), (1.4, [95, -20, -20]), (1.8, [0, 0, 0])]},
        'leftforearm': {'r': [(0, [0, 0, 0]), (0.35, [115, -25, 0]), (1.4, [115, -25, 0]), (1.8, [0, 0, 0])]},
        'head': {'r': [(0, [0, 0, 0]), (0.35, [5, 0, 0]), (1.4, [5, 0, 0]), (1.8, [0, 0, 0])]}}),
    'signal': anim(1.3, False, {
        'leftArm': {'r': [(0, [0, 0, 0]), (0.3, [165, 0, -15]), (0.55, [95, 0, -5]), (0.75, [160, 0, -15]), (0.95, [90, 0, -5]), (1.3, [0, 0, 0])]},
        'leftforearm': {'r': [(0, [0, 0, 0]), (0.3, [25, 0, 0]), (0.55, [5, 0, 0]), (0.75, [25, 0, 0]), (1.3, [0, 0, 0])]},
        'head': {'r': [(0, [0, 0, 0]), (0.3, [0, 30, 0]), (0.9, [0, -15, 0]), (1.3, [0, 0, 0])]}}),
    'roll': anim(0.6, False, {
        'waist': {'r': [(0, [0, 0, 0]), (0.15, [-70, 0, 0]), (0.3, [-180, 0, 0]), (0.45, [-290, 0, 0]), (0.6, [-360, 0, 0])],
                  'p': [(0, [0, 0, 0]), (0.15, [0, -5, 0]), (0.3, [0, -2, 0]), (0.45, [0, -5, 0]), (0.6, [0, 0, 0])]},
        'rightLeg': {'r': [(0, [0, 0, 0]), (0.15, [95, 0, 0]), (0.45, [95, 0, 0]), (0.6, [0, 0, 0])]},
        'leftLeg': {'r': [(0, [0, 0, 0]), (0.15, [95, 0, 0]), (0.45, [95, 0, 0]), (0.6, [0, 0, 0])]},
        'lowerrightleg': {'r': [(0, [0, 0, 0]), (0.15, [-110, 0, 0]), (0.45, [-110, 0, 0]), (0.6, [0, 0, 0])]},
        'lowerleftleg': {'r': [(0, [0, 0, 0]), (0.15, [-110, 0, 0]), (0.45, [-110, 0, 0]), (0.6, [0, 0, 0])]}}),
    'death': anim(0.9, False, {
        'waist': {'r': [(0, [0, 0, 0]), (0.25, [18, 8, 0]), (0.9, [90, 12, 0])], 'p': [(0, [0, 0, 0]), (0.25, [0, -1, 0]), (0.9, [0, -9.5, 0])]},
        'rightArm': {'r': [(0, [0, 0, 0]), (0.9, [140, 0, 35])]}, 'leftArm': {'r': [(0, [0, 0, 0]), (0.9, [125, 0, -40])]},
        'rightLeg': {'r': [(0, [0, 0, 0]), (0.9, [-12, 0, 6])]}, 'lowerrightleg': {'r': [(0, [0, 0, 0]), (0.5, [-50, 0, 0]), (0.9, [-10, 0, 0])]},
        'head': {'r': [(0, [0, 0, 0]), (0.9, [-25, 30, 0])]}}),
}

if __name__ == '__main__':
    os.makedirs(FIX, exist_ok=True); os.makedirs(RES + 'textures/entity', exist_ok=True)
    _, gun, gun_png = load(SRC + 'dc15s_geo.bbmodel', False)
    open(RES + 'textures/entity/dc15s.png', 'wb').write(gun_png)
    for n in NAMES:
        d, bones, png = load(SRC + n.capitalize() + '.bbmodel', True)
        json.dump(d, open(FIX + n.capitalize() + '.bbmodel', 'w'), separators=(',', ':'))
        write(n, bones)
        open(RES + f'textures/entity/{n}.png', 'wb').write(png)
    # бластер - отдельный файл: у него своя текстура
    only_gun = [['rightforearm', -1, [0, 0, 0], [0, 0, 0], []]]
    gun_bones(only_gun, gun)
    only_gun[1][1] = 0
    write('dc15s', only_gun)
    json.dump({'format_version': '1.8.0', 'animations': {f'animation.clone.{k}': v for k, v in ANIMS.items()}},
              open(RES + 'animations/clone.animation.json', 'w'))
    print('ok')
