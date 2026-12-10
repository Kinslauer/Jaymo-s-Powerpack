#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;
layout(location = 0) out vec4 fragColor;

// Fiery Combat's impact frame, re-authored as a post effect: a brief high-contrast monochrome world. The orange ring is
// drawn separately by FieryFeedback, and the existing impact_frames client setting turns both off.
void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float grey = dot(color, vec3(0.299, 0.587, 0.114));
    float contrast = clamp((grey - 0.42) * 1.9 + 0.48, 0.0, 1.0);
    contrast = smoothstep(0.04, 0.96, contrast);
    fragColor = vec4(vec3(contrast), 1.0);
}
