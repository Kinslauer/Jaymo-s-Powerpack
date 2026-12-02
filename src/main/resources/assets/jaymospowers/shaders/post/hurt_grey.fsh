#version 330
#extension GL_ARB_separate_shader_objects : require

uniform sampler2D InSampler;

layout(location = 0) in vec2 texCoord;

layout(std140) uniform HurtGreyConfig {
    float Strength;
};

layout(location = 0) out vec4 fragColor;

// Low health (Andy's AAA polish tips: "desaturate the screen ... at low health"): the world's colour drains toward its
// own greys, Strength of the way (0 to 1). Light and dark stay where they were, so nothing is hidden.
void main() {
    vec3 color = texture(InSampler, texCoord).rgb;
    float grey = dot(color, vec3(0.299, 0.587, 0.114));
    fragColor = vec4(mix(color, vec3(grey), Strength), 1.0);
}
