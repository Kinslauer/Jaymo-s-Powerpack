#version 150

uniform sampler2D DiffuseSampler;
uniform vec2 InSize;
uniform float BlurOpacity;
uniform float ScopeMode;
uniform float ScopeRadius;
uniform float EdgeFeather;
uniform float LowEdgeWidth;
uniform float BlurPixels;
uniform float PipEnabled;
uniform float PipBlend;
uniform float PipZoom;
uniform float PipRadius;
uniform float PipFeather;
uniform float PipEdgeDarkening;
uniform float PipCenterX;
uniform float PipCenterY;
uniform float PipSharpness;
uniform float PipHQ;
uniform float ScopeNativeStencil;

in vec2 texCoord;
out vec4 fragColor;

vec3 sampleColor(vec2 uv) {
    return texture(DiffuseSampler,clamp(uv, vec2(0.0), vec2(1.0))).rgb;
}

vec4 catmullWeights(float f) {
    float f2=f*f, f3=f2*f;
    return vec4(-0.5*f+f2-0.5*f3,
                1.0-2.5*f2+1.5*f3,
                0.5*f+2.0*f2-1.5*f3,
                -0.5*f2+0.5*f3);
}

vec3 lensColor(vec2 uv, float zoom) {
    vec3 c=sampleColor(uv);
    if(PipHQ<0.5) return c;
    vec2 px=1.0/max(InSize,vec2(1.0));
    vec3 a=sampleColor(uv+vec2(px.x,0));vec3 b=sampleColor(uv-vec2(px.x,0));
    vec3 d=sampleColor(uv+vec2(0,px.y));vec3 e=sampleColor(uv-vec2(0,px.y));
    vec3 lo=min(c,min(min(a,b),min(d,e))),hi=max(c,max(max(a,b),max(d,e)));
    return clamp(c+0.22*clamp(PipSharpness,0.0,1.25)*(c-(a+b+d+e)*0.25),lo,hi);
}

void main() {
    vec2 uv=clamp(texCoord,vec2(0.0),vec2(1.0));
    vec3 world=sampleColor(uv);
    vec2 center=vec2(0.5)+vec2(PipCenterX,PipCenterY);
    vec2 relative=uv-center;
    relative.x*=InSize.x/max(InSize.y,1.0);
    float radius=length(relative);
    float lowEdgeDistance=min(min(uv.x,1.0-uv.x),min(uv.y,1.0-uv.y));
    // A mild, smoothly-varying vignette DOF for ironsights and 1x optics.
    // Keep the central aiming region nearly sharp, while softly defocusing
    // the periphery without hard bands or low-resolution sampling.
    float clear=length((uv-0.5)/vec2(0.30,0.34));
    float lowMask=smoothstep(0.82,1.55,clear);
    lowMask=max(lowMask,1.0-smoothstep(0.01,clamp(LowEdgeWidth,0.05,0.14),lowEdgeDistance));
    lowMask*=smoothstep(0.82,1.20,clear);
    // Clamp the DOF clear-zone to the optic fit, not the screen center.
    // .235 + .035 formerly left a conspicuous bright ring OUTSIDE the metal.
    float safeScopeRadius=min(ScopeRadius,max(0.075,PipRadius-0.006));
    float safeFeather=min(max(0.002,EdgeFeather),0.006);
    float highMask=smoothstep(max(0.0,safeScopeRadius-safeFeather),safeScopeRadius+safeFeather,radius);
    // Native TaCZ stencil paints the entire moving lens AFTER this world
    // pass. Blur all of the outside world; do not leave a static clear halo.
    highMask=mix(highMask,1.0,clamp(ScopeNativeStencil,0.0,1.0));
    float outside=mix(lowMask,highMask,clamp(ScopeMode,0.0,1.0));
    float blurBlend=clamp(BlurOpacity,0.0,1.0)*outside;
    vec3 composite=world;
    if(blurBlend>0.001 && BlurPixels>0.001) {
        // Accurate isotropic Gaussian blur. The old 9-sample approximation
        // multiplied its bilinear tap distance by the raw 7px blur setting,
        // creating copies several pixels apart instead of a smooth kernel.
        // This 7x7 convolution is centered, symmetric and normalized.
        float stepPx = mix(clamp(BlurPixels*0.32,0.08,6.4),clamp(BlurPixels*0.26,0.65,2.2),clamp(ScopeMode,0.0,1.0));
        float sigmaPx = mix(max(0.12,BlurPixels*0.50),max(0.75,BlurPixels*0.48),clamp(ScopeMode,0.0,1.0));
        float weights[7];
        float weightTotal = 0.0;
        for (int i = 0; i < 7; ++i) {
            float d = (float(i) - 3.0) * stepPx / sigmaPx;
            weights[i] = exp(-0.5 * d * d);
            weightTotal += weights[i];
        }
        vec3 blurred = vec3(0.0);
        vec2 texel = vec2(1.0) / max(InSize,vec2(1.0));
        for (int y = 0; y < 7; ++y) {
            for (int x = 0; x < 7; ++x) {
                vec2 displacement = vec2(float(x - 3),float(y - 3)) * (stepPx * texel);
                blurred += sampleColor(uv + displacement) * (weights[x] * weights[y]);
            }
        }
        vec3 blur = blurred / max(0.00001,weightTotal * weightTotal);
        composite=mix(world,blur,blurBlend);
    }
    float pip=clamp(PipEnabled*ScopeMode*PipBlend,0.0,1.0);
    if(pip>0.001) {
        float effectiveRadius=PipRadius; // never enlarge beyond optic radius
        float feather=max(0.001,PipFeather);
        // The mask is fully zero OUTSIDE effectiveRadius; no halo bleed.
        float lens=1.0-smoothstep(max(0.0,effectiveRadius-feather),effectiveRadius,radius);
        if(lens>0.001) {
            float zoom=max(1.0,PipZoom);
            // Aim axis: center of the camera projection (also TaCZ's
            // sight/bullet ray). Center only controls where the optic is
            // drawn, never where the magnified image looks.
            vec2 lensUv=clamp(vec2(0.5)+(uv-center)/zoom,vec2(0.0),vec2(1.0));
            vec3 scene=lensColor(lensUv,zoom);
            float rim=1.0-smoothstep(effectiveRadius*0.72,effectiveRadius,radius);
            scene*=1.0-clamp(PipEdgeDarkening,0.0,0.8)*(1.0-rim);
            // Keep only a narrow geometric feather at the optic edge.
            composite=mix(composite,scene,lens);
        }
    }
    fragColor=vec4(composite,1.0);
}
