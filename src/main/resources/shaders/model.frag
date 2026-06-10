#version 460 core

in vec3 vNormal;
in vec2 vUv;

uniform vec3 uLightDir;   // direction TO the light
uniform vec3 uAmbient;
uniform vec3 uTeamColor;
uniform vec4 uTint;       // rgb multiplier + alpha (ghost previews)
uniform sampler2D uTex;

out vec4 fragColor;

void main() {
    vec4 tex = texture(uTex, vUv);
    // pure-magenta atlas texels are the team-color mask
    float teamMask = step(0.8, tex.r) * step(0.8, tex.b) * (1.0 - step(0.3, tex.g));
    vec3 albedo = mix(tex.rgb, uTeamColor, teamMask);
    vec3 n = normalize(vNormal);
    float diff = max(dot(n, normalize(uLightDir)), 0.0);
    vec3 col = albedo * (uAmbient + vec3(diff * 0.95));
    fragColor = vec4(col * uTint.rgb, uTint.a);
}
