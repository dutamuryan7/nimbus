#version 330

in vec4 vertexColor;

out vec4 fragColor;

void main() {
    // Faded-out cloud must not write depth either (it would hide other layers behind nothing).
    if (vertexColor.a < 0.004) {
        discard;
    }
    fragColor = vertexColor;
}
