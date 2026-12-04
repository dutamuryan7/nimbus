#version 330

// Distant Horizons' far terrain depth (Iris' DH depth texture) written into the main depth buffer in the overlay
// clouds' projection, so the clouds' depth test sees far mountains. See NimbusDhDepth.

uniform sampler2D DhDepth;

layout(std140) uniform NimbusDh {
    mat4 DhInverseProjection; // any projection with the camera's fov: only gives the view ray
    mat4 CloudProjection;
    vec4 Params; // x: 1 = cloud depth range 0..1, y: DH depth mode (0 fwd -1..1, 1 fwd 0..1, 2 rev 0..1, 3 rev -1..1), zw: screen size
    vec4 Planes; // x: DH near, y: DH far, z: 1 = DhInverseProjection is DH's exact projection (unproject the depth itself)
};

out vec4 fragColor;

void main() {
    vec2 uv = gl_FragCoord.xy / Params.zw;
    float d = texelFetch(DhDepth, ivec2(uv * vec2(textureSize(DhDepth, 0))), 0).r;
    int mode = int(Params.y + 0.5);
    bool reverse = mode >= 2;
    if (reverse ? d <= 0.0 : d >= 1.0) {
        discard; // no DH terrain here (cleared depth)
    }
    vec3 pos;
    if (Planes.z > 0.5) {
        // DH builds its reversed projection 0..1 and its forward one -1..1.
        vec4 p = DhInverseProjection * vec4(uv * 2.0 - 1.0, reverse ? d : 2.0 * d - 1.0, 1.0);
        pos = p.xyz / p.w;
    } else {
        float n = Planes.x;
        float f = Planes.y;
        float dist; // view depth in blocks
        if (mode == 1) {
            dist = n * f / (f - d * (f - n));
        } else if (mode == 2) {
            dist = n * f / (n + d * (f - n));
        } else {
            float z = mode == 3 ? 1.0 - 2.0 * d : 2.0 * d - 1.0;
            dist = 2.0 * n * f / (f + n - z * (f - n));
        }
        vec4 p = DhInverseProjection * vec4(uv * 2.0 - 1.0, 0.0, 1.0);
        vec3 ray = p.xyz / p.w;
        pos = ray * (dist / -ray.z);
    }
    vec4 clip = CloudProjection * vec4(pos, 1.0);
    float z = clip.z / clip.w;
    gl_FragDepth = clamp(Params.x > 0.5 ? z : z * 0.5 + 0.5, 0.0, 1.0);
    fragColor = vec4(0.0);
}
