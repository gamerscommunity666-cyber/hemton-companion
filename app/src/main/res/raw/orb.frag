#ifdef GL_FRAGMENT_PRECISION_HIGH
precision highp float;
#else
precision mediump float;
#endif

uniform vec2 uRes;
uniform float uPhase;    // wave clock
uniform float uSwirl;    // swirl angle
uniform float uEnergy;   // 0..1 how lively the liquid is
uniform float uLevel;    // 0..1 audio amplitude
uniform float uRipple;   // 0..1 listening rings
uniform float uThink;    // 0..1 inner light
uniform float uScale;    // activation grow
uniform float uBob;      // floating offset

const float R = 1.0;     // outer glass radius
const float RI = 0.93;   // inner radius (glass thickness)
const int STEPS = 32;

// view <-> liquid space: camera looks slightly down so the surface is visible
vec3 toW(vec3 v)   { return vec3(v.x, 0.955 * v.y + 0.296 * v.z, 0.955 * v.z - 0.296 * v.y); }
vec3 toV(vec3 v)   { return vec3(v.x, 0.955 * v.y - 0.296 * v.z, 0.955 * v.z + 0.296 * v.y); }

float wave(vec2 p) {   // p = (x, z) in liquid space
    float c = cos(uSwirl), s = sin(uSwirl);
    vec2 q = vec2(c * p.x - s * p.y, s * p.x + c * p.y);
    float a = 0.035 + 0.11 * uEnergy + 0.10 * uLevel;
    float h = sin(q.x * 3.1 + uPhase * 1.3) * 0.55
            + sin(q.y * 4.3 - uPhase * 1.7) * 0.30
            + sin((q.x + q.y) * 7.0 + uPhase * 2.3) * 0.15;
    h += 0.25 * uLevel * sin(length(q) * 14.0 - uPhase * 4.0);
    return -0.05 + a * h + 0.10 * uThink * (dot(q, q) - 0.4);
}

// premultiplied "over": paint c on top of what is already there
void over(inout vec3 col, inout float a, vec3 c, float ca) {
    ca = clamp(ca, 0.0, 1.0);
    col = c * ca + col * (1.0 - ca);
    a = ca + a * (1.0 - ca);
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

// soft curved window reflection: an arc at radius rad, centred on angle ang
float arc(vec2 p, float rad, float width, float ang, float span, float soft) {
    float an = atan(p.y, p.x);
    float da = abs(mod(an - ang + 3.14159265, 6.2831853) - 3.14159265);
    float taper = 1.0 - smoothstep(span * 0.45, span, da);
    float w = width * (0.35 + 0.65 * taper);
    return (1.0 - smoothstep(w - soft, w + soft, abs(length(p) - rad))) * taper;
}

void main() {
    vec2 uv = (2.0 * gl_FragCoord.xy - uRes) / min(uRes.x, uRes.y);
    uv *= 1.36;                       // leave room for rings and glow
    uv = (uv - vec2(0.0, uBob)) / uScale;
    float r = length(uv);
    float px = 2.72 / (min(uRes.x, uRes.y) * uScale);

    // outside the glass: glow and sound ripples
    float outside = smoothstep(R - px, R + px, r);
    float d = max(r - R, 0.0);
    float glow = exp(-d * 11.0) * (0.14 + 0.25 * uLevel + 0.12 * uThink);
    float ring = pow(0.5 + 0.5 * sin(d * 34.0 - uPhase * 5.0), 6.0)
               * (1.0 - smoothstep(0.03, 0.34, d)) * uRipple * (0.3 + 0.7 * uLevel);
    float oa = clamp(glow + ring, 0.0, 1.0) * outside;
    vec3 outCol = vec3(0.45, 0.72, 1.0) * oa;
    if (r > R + px) { gl_FragColor = vec4(outCol, oa); return; }

    vec2 p = uv * min(1.0, (R - 0.001) / max(r, 0.001));
    vec3 n = vec3(p, sqrt(max(R * R - dot(p, p), 0.0)));
    float rr = length(p);
    float edge = pow(1.0 - n.z, 2.0);

    vec3 col = vec3(0.0);
    float a = 0.0;

    // 1. icy glass body: clear in the middle, denser and bluer towards the rim
    vec3 body = mix(vec3(0.56, 0.74, 0.96), vec3(0.76, 0.89, 1.0), smoothstep(-0.7, 0.8, p.y));
    body = mix(body, vec3(0.38, 0.60, 0.92), smoothstep(0.55, 1.0, rr) * 0.6);
    over(col, a, body, 0.42 + 0.38 * edge);

    // 2. liquid inside, with a moving surface
    vec3 view = vec3(0.0, 0.0, -1.0);
    vec3 rd = normalize(mix(view, refract(view, n, 1.0 / 1.45), 0.22));
    float b = dot(n, rd);
    float disc = b * b - (dot(n, n) - RI * RI);
    if (disc > 0.0) {
        float t0 = -b - sqrt(disc);
        float dt = 2.0 * sqrt(disc) / float(STEPS);
        float inside = 0.0;
        float first = -1.0;
        bool fromAbove = false;
        for (int i = 0; i < STEPS; i++) {
            float t = t0 + dt * (float(i) + 0.5);
            vec3 q = toW(n + rd * t);
            float f = q.y - wave(q.xz) - 0.02;
            float w = clamp(0.5 - f / (abs(toW(rd).y) * dt + 0.004), 0.0, 1.0);
            inside += w * dt;
            if (first < 0.0 && w > 0.5) { first = t; fromAbove = i > 0; }
        }
        if (first >= 0.0) {
            vec3 q = toW(n + rd * first);
            vec3 liq = mix(vec3(0.46, 0.72, 1.0), vec3(0.22, 0.48, 0.97),
                           clamp(-q.y * 0.9 + 0.2, 0.0, 1.0));
            float la = (1.0 - exp(-inside * 2.0)) * 0.76;
            if (fromAbove) {
                float e = 0.03;
                float h = wave(q.xz);
                vec3 sn = toV(normalize(vec3(h - wave(q.xz + vec2(e, 0.0)), e,
                                             h - wave(q.xz + vec2(0.0, e)))));
                float glint = pow(max(dot(sn, normalize(vec3(-0.3, 0.8, 0.5))), 0.0), 12.0);
                liq = mix(liq, vec3(0.64, 0.82, 1.0), 0.45) + glint * 0.22;
                liq += smoothstep(RI - 0.09, RI, length(q)) * 0.28;   // meniscus
            }
            over(col, a, min(liq, 1.0), la);
        }
    }

    // 3. light gathered at the bottom, and drifting while thinking
    float pool = arc(p, 0.76, 0.14, -1.75, 1.35, 0.14);
    over(col, a, vec3(0.90, 0.98, 1.0), pool * (0.75 + 0.2 * uLevel));
    vec2 lp = vec2(0.42 * cos(uSwirl * 2.0), 0.22 * sin(uSwirl * 3.0));
    over(col, a, vec3(0.97, 1.0, 1.0), exp(-12.0 * length(p - lp)) * uThink);

    // 4. fine bubbles suspended in the glass, slowly rising
    vec2 g = p * 17.0 + vec2(0.0, -uPhase * 17.0 / (20.0 * 3.14159265));
    g.y = p.y * 17.0 - uPhase * (34.0 / (20.0 * 3.14159265));
    vec2 cell = floor(g);
    cell.y = mod(cell.y, 34.0);
    vec2 jit = vec2(hash(cell + 3.1), hash(cell + 7.7)) * 0.6 + 0.2;
    float dot1 = 1.0 - smoothstep(0.04, 0.13, length(fract(g) - jit));
    over(col, a, vec3(1.0), dot1 * step(0.86, hash(cell)) * (1.0 - smoothstep(0.7, 0.9, rr)) * 0.8);

    // 5. reflections of studio windows, curved to the glass
    float sheen = smoothstep(0.02, 0.5, p.y - 0.28 * p.x * p.x - 0.12)
                * (1.0 - smoothstep(0.55, 0.92, rr));
    over(col, a, vec3(0.93, 0.97, 1.0), sheen * 0.30);
    over(col, a, vec3(0.24, 0.47, 0.86), arc(p, 0.86, 0.10, 0.02, 0.85, 0.05) * 0.75);
    over(col, a, vec3(0.92, 0.97, 1.0), arc(p, 0.82, 0.085, 2.92, 0.62, 0.018) * 0.90);
    over(col, a, vec3(1.0), arc(p, 0.91, 0.045, 0.42, 0.55, 0.014) * 0.92);
    over(col, a, vec3(1.0), arc(p, 0.93, 0.020, 2.20, 0.60, 0.012) * 0.85);
    over(col, a, vec3(0.94, 0.99, 1.0), arc(p, 0.93, 0.030, -1.15, 0.95, 0.015) * 0.85);
    vec2 h1 = (p - vec2(-0.66, 0.30)) * vec2(2.6, 1.0);
    over(col, a, vec3(1.0), 1.0 - smoothstep(0.05, 0.14, length(h1)));

    // 6. crisp outer skin
    float skin = smoothstep(R - 0.045, R - 0.008, r);
    vec3 skinCol = mix(vec3(0.42, 0.65, 0.96), vec3(0.93, 0.98, 1.0),
                       smoothstep(0.1, 0.95, abs(p.y)));
    over(col, a, skinCol, skin * 0.85);

    gl_FragColor = mix(vec4(col, a), vec4(outCol, oa), outside);
}
