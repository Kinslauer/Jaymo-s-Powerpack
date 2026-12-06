#version 150
uniform sampler2D Sampler0;
uniform sampler2D Sampler1;
uniform sampler2D Sampler2;
uniform vec2 ScreenSize;
uniform vec2 LensCenter;
uniform vec2 LensRadius;
uniform int ContourReady;
uniform vec4 ContourRect;
uniform vec2 ContourSize;
uniform float Distortion;
uniform float Aberration;
uniform float EdgeWidth;
uniform float VignetteStrength;
uniform float VignetteWidth;
uniform vec3 LensTint;
uniform int VisionMode;
uniform int ThermalReady;
uniform float VisionGain;
uniform float VisionNoise;
uniform float SensorTime;
uniform float OverhaulInvZoom;
uniform vec2 OverhaulReticleCenter;
uniform vec2 OverhaulOpticalCenter;
uniform vec2 OverhaulSourceCenter;
uniform float OverhaulVisibility;
uniform float OverhaulGlassDay;
out vec4 fragColor;
vec2 bounded(vec2 p){vec2 h=vec2(.5)/max(ScreenSize,vec2(1));return clamp(p,h,vec2(1)-h);}
vec3 stableSample(vec2 uv) {
    ivec2 size=textureSize(Sampler0,0);
    vec2 p=clamp(uv,vec2(0.5)/vec2(size),vec2(1.0)-vec2(0.5)/vec2(size))*vec2(size)-0.5;
    ivec2 b=ivec2(floor(p)); vec2 f=fract(p);
    ivec2 hi=size-ivec2(1);
    vec3 a=texelFetch(Sampler0,clamp(b,ivec2(0),hi),0).rgb;
    vec3 c=texelFetch(Sampler0,clamp(b+ivec2(1,0),ivec2(0),hi),0).rgb;
    vec3 d=texelFetch(Sampler0,clamp(b+ivec2(0,1),ivec2(0),hi),0).rgb;
    vec3 e=texelFetch(Sampler0,clamp(b+ivec2(1,1),ivec2(0),hi),0).rgb;
    return mix(mix(a,c,f.x),mix(d,e,f.x),f.y);
}

float brightness(vec3 c){return dot(c,vec3(.2126,.7152,.0722));}
float noise(){return fract(sin(dot(floor(gl_FragCoord.xy),vec2(19.19,83.71))+floor(SensorTime*30.)*19.83)*43758.54)-.5;}
float boundary(vec2 uv){
 if(ContourReady==0)return max(0.,1.-length((uv-LensCenter)/max(LensRadius,vec2(.00001))));
 vec2 grid=ContourRect.zw/max(ContourSize,vec2(1));
 ivec2 idx=ivec2(clamp(floor((gl_FragCoord.xy-ContourRect.xy)/grid),vec2(0),ContourSize-1.));
 vec4 k=floor(texelFetch(Sampler2,idx,0)*255.+.5);
 vec2 xy=k.rb*256.+k.ga-1.;
 if(xy.x<0.)return 1000000.;
 return max(0.,distance(gl_FragCoord.xy,ContourRect.xy+(xy+.5)*grid)-.5*min(grid.x,grid.y))/max(1.,min(LensRadius.x*ScreenSize.x,LensRadius.y*ScreenSize.y));
}
// Interpolate the contour distances at neighboring cells to suppress grid seams.
float opticalBoundary(vec2 uv){
 if(ContourReady==0)return boundary(uv);
 vec2 grid=ContourRect.zw/max(ContourSize,vec2(1));
 vec2 p=(gl_FragCoord.xy-ContourRect.xy)/grid-.5;
 vec2 t=fract(p); ivec2 b=ivec2(floor(p));
 float total=0.,weight=0.;
 for(int j=0;j<2;j++)for(int i=0;i<2;i++){
  ivec2 idx=clamp(b+ivec2(i,j),ivec2(0),ivec2(ContourSize)-1);
  vec4 k=floor(texelFetch(Sampler2,idx,0)*255.+.5);
  vec2 xy=k.rb*256.+k.ga-1.;
  float w=(i==0?1.-t.x:t.x)*(j==0?1.-t.y:t.y);
  if(xy.x>=0.&&xy.y>=0.){
   total+=w*max(0.,distance(gl_FragCoord.xy,ContourRect.xy+(xy+.5)*grid)-.5*min(grid.x,grid.y));weight+=w;
  }
 }
 if(weight<.00001)return 1000000.;
 return total/weight/max(1.,min(LensRadius.x*ScreenSize.x,LensRadius.y*ScreenSize.y));
}
vec3 palette(float h){
 vec3 a=vec3(.015,.01,.06),b=vec3(.30,.025,.48),c=vec3(.9,.1,.035),d=vec3(1.,.82,.12);
 if(h<.35)return mix(a,b,h/.35);
 if(h<.65)return mix(b,c,(h-.35)/.30);
 if(h<.85)return mix(c,d,(h-.65)/.20);
 return mix(d,vec3(1),(h-.85)/.15);
}
void main(){
 vec2 uv=gl_FragCoord.xy/max(ScreenSize,vec2(1));
 vec2 offset=uv-LensCenter;
 float dist=VisionMode==0?opticalBoundary(uv):boundary(uv);
 float rim=EdgeWidth>0.?1.-smoothstep(0.,max(.00001,min(.465*EdgeWidth,1.)),dist):0.;
 bool heatMode=VisionMode>=3;
 float zoom=(heatMode||VisionMode==0)?clamp(OverhaulInvZoom,.0416667,1.):1.;
 // Sample visible colour and the native heat mask at the identical magnified coordinate.
 // Keep thermal and night-vision sampling unchanged; optical lenses use a soft inner annulus.
 float opticalBend=smoothstep(.045,.12,dist)*(1.-smoothstep(.22,.40,dist));
 vec2 p=bounded(LensCenter+offset*zoom-offset*Distortion*rim*zoom);
 if(heatMode){
  vec2 aim=all(greaterThanEqual(OverhaulReticleCenter,vec2(0.)))?OverhaulReticleCenter:LensCenter;
  vec2 ray=uv-aim;
  p=bounded(aim+ray*zoom*(1.-Distortion*rim));
 }
 if(VisionMode==0){
   vec2 aim=(all(greaterThanEqual(OverhaulOpticalCenter,vec2(0.)))&&all(lessThanEqual(OverhaulOpticalCenter,vec2(1.))))?OverhaulOpticalCenter:LensCenter;
   vec2 source=all(greaterThanEqual(OverhaulSourceCenter,vec2(0.)))&&all(lessThanEqual(OverhaulSourceCenter,vec2(1.)))?OverhaulSourceCenter:aim;
   p=bounded(source+(uv-aim)*zoom*(1.+.055*opticalBend));
 }
 vec2 ca=VisionMode==0?offset*Aberration*rim*zoom:vec2(0);
 vec3 base=vec3(texture(Sampler0,bounded(p-ca)).r,texture(Sampler0,p).g,texture(Sampler0,bounded(p+ca)).b);
 if(VisionMode==0){
   base=vec3(stableSample(bounded(p-ca)).r,stableSample(p).g,stableSample(bounded(p+ca)).b);
 }

 vec3 result=base*LensTint;
 if(VisionMode==1||VisionMode==2){
   float signal=clamp(1.-exp(-pow(max(brightness(base),0.),.65)*VisionGain)+noise()*VisionNoise,0.,1.);
   result=signal*(VisionMode==1?vec3(.18,1.,.28):vec3(.82,.94,1.));
 }else if(heatMode){
   float heatMask=ThermalReady!=0?texture(Sampler1,p).r:0.;
   float detail=clamp(brightness(base),0.,1.);
   float h=clamp(mix(.06+.24*detail,.78+.20*detail,heatMask)+noise()*VisionNoise,0.,1.);
   result=VisionMode==3?vec3(h):(VisionMode==4?vec3(1.-h):palette(h));
 }
 float shade=0.;
 if(VignetteStrength>0.&&VignetteWidth>0.){float f=dist/max(.00001,.155*VignetteWidth);shade=clamp(exp(-f*f)*VignetteStrength,0.,.18);}
 if(VisionMode==0){
   float d=dist/.135;
   shade=.80*exp(-.5*d*d)*(1.-smoothstep(.25,.40,dist));
 }
 vec3 optical=result*(1.-shade);
 if(VisionMode==0&&all(greaterThanEqual(OverhaulSourceCenter,vec2(0.)))) optical=mix(mix(vec3(.001,.002,.0035),vec3(.045,.065,.075),OverhaulGlassDay),optical,clamp(OverhaulVisibility,0.,1.));
 if(VisionMode==0){
 float rimLight=exp(-pow((dist-0.075)/0.09,2.0))*smoothstep(-0.8,0.75,offset.y/max(LensRadius.y,0.0001));
 optical+=mix(vec3(0.0008,0.0015,0.003),vec3(0.023,0.032,0.038),OverhaulGlassDay)*rimLight;
 }
 fragColor=vec4(optical,1.);
}
