#version 150

// Spell light for the glow. Extract = 1: what the spell effects added to the picture (after them minus before them),
// so the sky, snow and lamps never glow. Both passes blur along Dir, or toward Light when Rays = 1.
uniform sampler2D DiffuseSampler;
uniform sampler2D BeforeSampler;

uniform float Extract;
uniform float Rays;
uniform vec2 Dir;
uniform vec2 Light;

in vec2 texCoord;

out vec4 fragColor;

vec3 light(vec2 uv) {
    vec3 c = texture(DiffuseSampler, uv).rgb;
    if (Extract > 0.5) c = max(c - texture(BeforeSampler, uv).rgb - 0.04, 0.0);
    return c;
}

void main() {
    vec3 sum = vec3(0.0);
    float total = 0.0;
    if (Rays > 0.5) {
        vec2 to = (Light - texCoord) * Dir.x;
        for (int i = 0; i < 12; i++) {
            float w = 1.0 - float(i) / 13.0;
            sum += light(clamp(texCoord + to * float(i) / 12.0, 0.0, 1.0)) * w;
            total += w;
        }
    } else {
        for (int i = -6; i <= 6; i++) {
            float w = exp(-float(i * i) / 14.0);
            sum += light(clamp(texCoord + Dir * float(i), 0.0, 1.0)) * w;
            total += w;
        }
    }
    fragColor = vec4(sum / total, 1.0);
}
