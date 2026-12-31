#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform RippleConfig {
    float Strength;
    float Time;
};

layout(location = 0) out vec4 fragColor;

// The ground gives on Longbone: a ripple runs outwards from the middle of the picture, and the picture is drawn a little towards it.
// After the screen warp (warp.fsh) of The End Update by Vis, with their permission. Strength 0 to 1; Time in seconds runs the rings.
void main() {
    vec2 size = vec2(textureSize(InSampler, 0));
    float aspect = size.x / size.y;
    vec2 d = texCoord - 0.5;
    d.x *= aspect;
    float r = length(d);
    vec2 dir = r > 1.0e-5 ? d / r : vec2(0.0);
    float wave = sin(r * 34.0 - Time * 16.0) * exp(-r * 2.6);
    float pull = (1.0 - exp(-r * 4.0)) * 0.6;
    float shift = Strength * (0.022 * wave - 0.030 * pull);
    vec2 uv = texCoord + vec2(dir.x / aspect, dir.y) * shift;
    fragColor = vec4(texture(InSampler, clamp(uv, vec2(0.001), vec2(0.999))).rgb, 1.0);
}
