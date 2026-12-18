#version 150

// The one full-resolution pass of the screen filters (docs/VFX-PASS2.md section 9, slot C): bend the picture,
// sample it, colour it, ink it. Every strength at 0 gives the scene back unchanged. Positions are in screen units
// (0 to 1), radii in screen heights.
uniform sampler2D DiffuseSampler;
uniform sampler2D GlowSampler;
uniform sampler2D PrevSampler;

uniform vec2 InSize;
uniform vec4 Ripple0;   // centre, radius, strength
uniform vec4 Ripple1;
uniform vec4 Swirl;     // centre, radius, twist in radians
uniform float SwirlDark;
uniform float SwirlNegative;
uniform vec2 Shimmer;   // strength, time
uniform vec4 Lens;      // focus, radial blur, aberration
uniform vec4 Pop;       // the hue that keeps its colour, how grey the rest goes
uniform vec4 Grade;     // tint, strength
uniform float Ink;
uniform vec4 Frame;     // ink colour, strength
uniform float FrameInvert;
uniform float WhiteOut;
uniform float Vignette;
uniform vec2 Grain;     // strength, seed
uniform vec4 Glow;      // tint, strength
uniform float Feedback;
// a blast's
uniform vec4 Front;     // pressure wave: centre, radius, strength
uniform vec4 FrontTint;
uniform float FrontPull;
uniform vec4 Flare;     // burning light: centre, radius, turn of its rays
uniform vec4 FlareTint; // colour, strength
uniform vec4 Shatter;   // broken glass: centre, seed, strength
uniform vec4 Dots;      // printed dots: colour, strength
uniform vec4 Scorch;    // charred edges: colour of the burning line, strength
uniform vec2 Glitch;    // torn picture: strength, seed

in vec2 texCoord;

out vec4 fragColor;

const vec3 LUMA = vec3(0.299, 0.587, 0.114);

vec2 aspect() {
    return vec2(InSize.x / InSize.y, 1.0);
}

vec2 ripple(vec2 uv, vec4 r) {
    if (r.w <= 0.0) return vec2(0.0);
    vec2 d = (uv - r.xy) * aspect();
    float l = max(length(d), 0.0001);
    float width = 0.045 + r.z * 0.10;
    float x = (l - r.z) / width;
    return d / l / aspect() * (x * exp(-x * x * 2.0)) * r.w * 0.12;
}

float hash(vec2 p) {
    return fract(sin(dot(p, vec2(12.9898, 78.233))) * 43758.5453);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash(i), hash(i + vec2(1.0, 0.0)), f.x), mix(hash(i + vec2(0.0, 1.0)), hash(i + vec2(1.0, 1.0)), f.x), f.y);
}

// which piece of glass this is (xy), how near its edge (z: 0 at the crack)
vec3 pane(vec2 uv) {
    vec2 d = (uv - Shatter.xy) * aspect();
    // pieces are small near the blow and long away from it
    float l = length(d);
    vec2 p = vec2(atan(d.y, d.x + 0.00001) * 2.2282, log(l + 0.06) * 2.6) + Shatter.z;
    vec2 cell = floor(p);
    float first = 9.0, second = 9.0;
    vec2 id = cell;
    for (int y = -1; y <= 1; y++) {
        for (int x = -1; x <= 1; x++) {
            vec2 c = cell + vec2(float(x), float(y));
            // 14 columns go once round
            vec2 h = vec2(mod(c.x, 14.0), c.y);
            vec2 q = c + 0.15 + 0.7 * vec2(hash(h), hash(h + 37.0)) - p;
            float far = dot(q, q);
            if (far < first) { second = first; first = far; id = h; }
            else if (far < second) second = far;
        }
    }
    return vec3(id, sqrt(second) - sqrt(first));
}

vec2 bend(vec2 uv) {
    vec2 o = uv + ripple(uv, Ripple0) + ripple(uv, Ripple1);
    if (Front.w > 0.0) {
        vec2 d = (uv - Front.xy) * aspect();
        float l = max(length(d), 0.0001);
        if (FrontPull > 0.0) {
            o += d / aspect() * FrontPull * 0.45 * exp(-l * l * 5.0);
        } else {
            float w = 0.06 + Front.z * 0.12, x = (l - Front.z) / w;
            o -= d / l / aspect() * exp(-x * x) * Front.w * 0.075;
        }
    }
    if (Glitch.x > 0.0) {
        float row = floor(uv.y * 26.0), r = hash(vec2(row, Glitch.y));
        o.x += step(1.0 - 0.45 * Glitch.x, r) * (hash(vec2(row + 7.0, Glitch.y)) - 0.5) * 0.11 * Glitch.x;
    }
    if (Swirl.w != 0.0) {
        vec2 d = (o - Swirl.xy) * aspect();
        float k = (1.0 - smoothstep(0.0, Swirl.z, length(d)));
        float a = Swirl.w * k * k;
        d = mat2(cos(a), sin(a), -sin(a), cos(a)) * d * (1.0 - 0.12 * k);
        o = Swirl.xy + d / aspect();
    }
    if (Shimmer.x > 0.0) {
        // hot air: the lower third and the edges
        vec2 e = abs(uv - 0.5) * 2.0;
        float k = max(1.0 - smoothstep(0.0, 0.45, uv.y), smoothstep(0.7, 1.0, max(e.x, e.y)));
        o.x += sin(uv.y * 70.0 + Shimmer.y * 5.0) * 0.0022 * k * Shimmer.x;
        o.y += sin(uv.x * 45.0 + uv.y * 25.0 + Shimmer.y * 7.0) * 0.0016 * k * Shimmer.x;
    }
    return clamp(o, 0.0, 1.0);
}

float luma(vec2 uv) {
    return dot(texture(DiffuseSampler, clamp(uv, 0.0, 1.0)).rgb, LUMA);
}

float edges(vec2 uv) {
    vec2 p = 1.5 / InSize;
    float a = luma(uv + vec2(-p.x, -p.y)), b = luma(uv + vec2(0.0, -p.y)), c = luma(uv + vec2(p.x, -p.y));
    float d = luma(uv + vec2(-p.x, 0.0)), f = luma(uv + vec2(p.x, 0.0));
    float g = luma(uv + vec2(-p.x, p.y)), h = luma(uv + vec2(0.0, p.y)), i = luma(uv + vec2(p.x, p.y));
    float x = (c + 2.0 * f + i) - (a + 2.0 * d + g), y = (g + 2.0 * h + i) - (a + 2.0 * b + c);
    return smoothstep(0.25, 0.75, sqrt(x * x + y * y));
}

void main() {
    vec2 uv = bend(texCoord);
    float crack = 0.0, facet = 0.0;
    if (Shatter.w > 0.0) {
        vec3 p = pane(texCoord);
        vec2 turn = vec2(hash(p.xy), hash(p.xy + 11.0)) - 0.5;
        uv = clamp(uv + turn * 0.05 * Shatter.w, 0.0, 1.0);
        crack = (1.0 - smoothstep(0.0, 0.045, p.z)) * Shatter.w;
        facet = turn.x * 0.22 * Shatter.w;
    }
    vec3 col;
    if (Lens.z > 0.0 || Lens.w > 0.0) {
        vec2 out_ = uv - Lens.xy;
        float far = length(out_ * aspect());
        vec2 split = out_ * far * Lens.w * 0.02;
        vec3 sum = vec3(0.0);
        for (int i = 0; i < 6; i++) {
            vec2 at = uv - out_ * Lens.z * 0.08 * float(i) / 5.0 * smoothstep(0.05, 0.6, far);
            sum.r += texture(DiffuseSampler, clamp(at + split, 0.0, 1.0)).r;
            sum.g += texture(DiffuseSampler, at).g;
            sum.b += texture(DiffuseSampler, clamp(at - split, 0.0, 1.0)).b;
        }
        col = sum / 6.0;
    } else {
        col = texture(DiffuseSampler, uv).rgb;
    }
    if (Glitch.x > 0.0) {
        float split = 0.007 * Glitch.x;
        col.r = mix(col.r, texture(DiffuseSampler, clamp(uv + vec2(split, 0.0), 0.0, 1.0)).r, 0.9);
        col.b = mix(col.b, texture(DiffuseSampler, clamp(uv - vec2(split, 0.0), 0.0, 1.0)).b, 0.9);
    }
    if (Feedback > 0.0) col = mix(col, max(col, texture(PrevSampler, uv).rgb * 0.97), Feedback);

    float lum = dot(col, LUMA);
    if (Pop.w > 0.0) {
        // pixels close to the spell's hue keep their colour, the world goes grey
        vec3 chroma = col - lum, hue = Pop.rgb - dot(Pop.rgb, LUMA);
        float keep = smoothstep(0.55, 0.9, dot(chroma, hue) / max(0.0001, length(chroma) * length(hue)));
        col = mix(col, mix(vec3(lum), col, 0.35), Pop.w * (1.0 - keep));
    }
    if (Grade.w > 0.0) {
        vec3 graded = mix(col * mix(vec3(1.0), Grade.rgb * 1.5, 0.6), Grade.rgb, 0.12);
        col = mix(col, graded, Grade.w);
    }
    if (Glow.w > 0.0) {
        vec3 g = texture(GlowSampler, uv).rgb;
        g = mix(g, dot(g, LUMA) * Glow.rgb * 1.6, 0.45) * Glow.w;
        // a soft ceiling: the glow never washes the picture out
        g = 0.55 * (1.0 - exp(-max(g, 0.0) / 0.55));
        col = 1.0 - (1.0 - col) * (1.0 - g);
    }
    if (Swirl.z > 0.0) {
        float k = 1.0 - smoothstep(Swirl.z * 0.2, Swirl.z, length((texCoord - Swirl.xy) * aspect()));
        col = mix(col, 1.0 - col, k * SwirlNegative);
        col = mix(col, vec3(dot(col, LUMA)) * 0.35, k * SwirlDark);
    }
    if (Dots.w > 0.0) {
        // a printed page: the darker the picture, the larger the dot; the middle tones only
        vec2 q = mat2(0.866, 0.5, -0.5, 0.866) * texCoord * InSize / (InSize.y / 75.0);
        float shade = 1.0 - dot(col, LUMA);
        float dotted = 1.0 - smoothstep(-0.08, 0.08, length(fract(q) - 0.5) - shade * 0.55);
        float away = smoothstep(0.25, 0.8, length((texCoord - 0.5) * aspect()));
        col = mix(col, mix(col * 1.15, Dots.rgb * 0.22, dotted), Dots.w * (0.25 + 0.75 * away));
    }
    if (Front.w > 0.0 && FrontPull <= 0.0) {
        // the wave's lit rim and the thin air behind it
        float l = length((texCoord - Front.xy) * aspect()), w = 0.012 + Front.z * 0.035;
        float x = (l - Front.z) / w;
        col *= 1.0 - 0.28 * Front.w * (1.0 - smoothstep(-5.0, 0.0, x)) * smoothstep(-14.0, -5.0, x) * (1.0 - clamp(dot(col, LUMA), 0.0, 1.0));
        col += mix(FrontTint.rgb, vec3(1.0), 0.45) * exp(-x * x) * Front.w * 0.42;
    }
    if (FlareTint.w > 0.0) {
        vec2 d = (texCoord - Flare.xy) * aspect();
        float l = length(d), a = atan(d.y, d.x + 0.00001) + Flare.w;
        float rays = pow(abs(cos(a * 3.0)), 24.0) + 0.5 * pow(abs(cos(a * 5.0 + 1.3)), 40.0);
        float light = exp(-l * l / (Flare.z * Flare.z * 0.35)) + rays * exp(-l / (Flare.z * 0.8)) * 0.6;
        vec3 hot = mix(FlareTint.rgb, vec3(1.0, 0.98, 0.92), clamp(light - 0.45, 0.0, 1.0));
        col = 1.0 - (1.0 - clamp(col, 0.0, 1.0)) * (1.0 - clamp(hot * light * FlareTint.w * 0.85, 0.0, 1.0));
    }
    if (Shatter.w > 0.0) {
        col = col * (1.0 + facet) + vec3(0.85, 0.93, 1.0) * crack * 0.65;
    }
    if (Ink > 0.0 || Frame.w > 0.0) {
        float edge = edges(uv);
        col = mix(col, vec3(0.04, 0.03, 0.05), edge * Ink);
        if (Frame.w > 0.0) {
            float tone = max(smoothstep(0.42, 0.50, dot(col, LUMA)) - edge, 0.0);
            tone = mix(tone, 1.0 - tone, FrameInvert);
            col = mix(col, mix(Frame.rgb, vec3(1.0, 0.985, 0.95), tone), Frame.w);
        }
    }
    col = mix(col, vec3(0.95, 0.97, 1.0), WhiteOut);
    if (Vignette > 0.0) {
        float v = smoothstep(0.45, 1.05, length((texCoord - 0.5) * vec2(1.15, 1.0)) * 1.45);
        col *= 1.0 - v * Vignette;
    }
    if (Scorch.w > 0.0) {
        // the picture burns in from its edges, never as far as the middle
        vec2 q = texCoord * aspect();
        vec2 e = min(texCoord, 1.0 - texCoord) * aspect();
        float rag = noise(q * 7.0) * 0.6 + noise(q * 19.0) * 0.28 + noise(q * 47.0) * 0.12;
        float b = min(e.x, e.y) - Scorch.w * (0.015 + 0.12 * rag);
        col = mix(col, vec3(0.03, 0.02, 0.02), 1.0 - smoothstep(-0.012, 0.012, b));
        col += mix(Scorch.rgb, vec3(1.0, 0.9, 0.7), 0.25) * exp(-abs(b) * 95.0) * min(1.0, Scorch.w * 1.5);
        col *= 1.0 - 0.45 * Scorch.w * (1.0 - smoothstep(0.0, 0.09, b));
    }
    if (Grain.x > 0.0) {
        vec2 cell = floor(texCoord * InSize / 2.0);
        float n = fract(sin(dot(cell + Grain.y, vec2(12.9898, 78.233))) * 43758.5453);
        col += (n - 0.5) * 0.10 * Grain.x;
    }
    fragColor = vec4(clamp(col, 0.0, 1.0), 1.0);
}
