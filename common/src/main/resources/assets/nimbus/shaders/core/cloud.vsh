#version 330

// Nimbus clouds. The mesh is static (one tile of the cloud pattern). Color is not a colour here:
// r = the face's baked brightness, g = how close the cell is to the cloud's edge (1 = edge, 0 = 3+ cells in; unused since Sun Glow),
// b = face index (see NORMALS; 6 = none, the outline), a = height in the cloud (0 = base, 1 = top).
// everything that changes per frame comes in through vanilla's DynamicTransforms block:
//   ModelViewMat   - camera rotation only
//   ColorModulator - cloud (or outline) colour and opacity
//   ModelOffset    - where this tile sits relative to the camera, in blocks
//   TextureMat[0].xy - how far clouds reach, in blocks (they fade out over the last 30%); inside-cloud fog 0..1
//   TextureMat[0].zw - sky blend strength; sky colour packed as r*65536 + g*256 + b (0..255 each)
//   TextureMat[1].xyz - light direction times its strength: faces towards it brighten, away darken
//   TextureMat[2].xyz - sun/moon direction times Sun Glow strength: cloud in front of it glows
//   TextureMat[3].xyz - rim colour
//   TextureMat[1..3].w - fog colour

#moj_import <minecraft:globals.glsl>
#moj_import <minecraft:dynamictransforms.glsl>
#moj_import <minecraft:projection.glsl>

in vec3 Position;
// Cell animation (NimbusClouds#quad): x = start as GameTime (0..1 = one day), y = 0 settled / 1 grow / 2 shrink.
in vec2 UV0;
in vec4 Color;
// Animating cells only: this corner relative to the cell centre, / 64.
in vec3 Normal;

out vec4 vertexColor;

const vec3 NORMALS[7] = vec3[](vec3(1, 0, 0), vec3(-1, 0, 0), vec3(0, 1, 0), vec3(0, -1, 0), vec3(0, 0, 1), vec3(0, 0, -1), vec3(0));
// Deepest inside a cloud you see about this far (blocks).
const float FOG_VIEW = 3.0;
// Same as NimbusClouds.ANIM_TICKS.
const float ANIM_TICKS = 10.0;

// From nothing to full size, slow first and fast at the end: tick 1 = 0%, tick 7 = 40%, tick 10 = 100%
// (t = (tick - 1) / 9; (6/9)^2.26 = 0.40).
float cellScale(float t) {
    return pow(clamp(t, 0.0, 1.0), 2.26);
}

void main() {
    vec3 local = Position;
    int mode = int(UV0.y + 0.5);
    if (mode > 0) {
        // A start still ahead (Cloud Change spreads its cells out) wraps to just under a day: not begun yet.
        float since = fract(GameTime - UV0.x);
        float age = since > 0.5 ? 0.0 : since * 24000.0 / ANIM_TICKS;
        float k = mode == 1 ? cellScale(age) : (age >= 1.0 ? 0.0 : cellScale(1.0 - age));
        local -= Normal * 64.0 * (1.0 - k);
    }
    vec3 pos = local + ModelOffset;
    gl_Position = ProjMat * ModelViewMat * vec4(pos, 1.0);
    float reach = TextureMat[0][0];
    float dist = length(pos);
    float fade = 1.0 - smoothstep(0.7 * reach, reach, length(pos.xz));
    vec3 normal = NORMALS[int(Color.b * 255.0 + 0.5)];
    float light = max(0.0, 1.0 + dot(normal, TextureMat[1].xyz));
    vec3 color = Color.r * light * ColorModulator.rgb;

    float skyBlend = TextureMat[0][2];
    if (skyBlend > 0.0) {
        float p = TextureMat[0][3];
        vec3 sky = vec3(floor(p / 65536.0), mod(floor(p / 256.0), 256.0), mod(p, 256.0)) / 255.0;
        color = mix(color, sky, skyBlend * (1.0 - Color.a));
    }

    // Sun Glow: the part of the cloud right in front of the sun (or moon) is brightest, fading outward
    // in every direction - a bright core plus a wide soft halo, no matter where the cloud's edges are.
    vec3 rimDir = TextureMat[2].xyz;
    float rimStrength = length(rimDir);
    if (rimStrength > 0.0 && dist > 0.0) {
        float facing = max(0.0, dot(pos / dist, rimDir / rimStrength));
        float glow = 0.55 * pow(facing, 6.0) + 0.9 * pow(facing, 40.0);
        color = mix(color, TextureMat[3].rgb, clamp(rimStrength * glow, 0.0, 1.0));
    }

    float fog = TextureMat[0][1];
    if (fog > 0.0) {
        vec3 fogColor = vec3(TextureMat[1].w, TextureMat[2].w, TextureMat[3].w);
        color = mix(color, fogColor, fog * smoothstep(0.0, mix(reach, FOG_VIEW, fog), dist));
    }
    vertexColor = vec4(color, ColorModulator.a * fade);
}
