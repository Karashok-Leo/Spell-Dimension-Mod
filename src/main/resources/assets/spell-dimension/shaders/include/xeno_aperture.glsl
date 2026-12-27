const float SKY_DEPTH = .9999999;
const vec3 purple = vec3(.51,.13,1.);
const vec3 frost = vec3(.76,.84,1.0);
const vec3 ink = vec3(.008,.002,.023);
#define time Phase.x

float hash(vec2 p) {
    vec3 v = fract(p.xyx * vec3(.1031,.103,.0973));
    v += dot(v, v.yzx+33.33);
    return fract((v.x+v.y)*v.z);
}
float noise(vec2 p) {
    vec2 a = floor(p), f = fract(p);
    f = f*f*(3.-2.*f);
    return mix(mix(hash(a),hash(a+vec2(1,0)),f.x),mix(hash(a+vec2(0,1)),hash(a+1.),f.x),f.y);
}
float fbm(vec2 p) {
    float v = 0., w = .52;
    for (int i=0; i<6; ++i) {
        v += noise(p)*w;
        p = mat2(1.68,1.27,-1.27,1.68)*p+9.8;
        w *= .49;
    }
    return v;
}
float fall(float x) { return 1./(1.+x*x); }

const vec3 indigo = vec3(.19,.105,.73);
const vec3 violet = vec3(.58,.175,1.);
const vec3 orchid = vec3(1.,.15,.67);
const vec3 ivory = vec3(.88,.83,1.);
float sq(float v) { return v*v; }
float sat(float v) { return clamp(v,0.,1.); }
float glow(float v,float width) { return exp2(-sq(v/width)); }
vec3 dice(vec2 seed) {
    vec3 p=fract(seed.xyx*vec3(.1031,.103,.0973));
    p+=dot(p,p.yxz+33.33);
    return fract((p.xxy+p.yxx)*p.zyx);
}

vec4 toneMap(vec3 color) {
    vec3 excess = max(color-.80,vec3(0.));
    return vec4(min(color,vec3(.80)) + excess/(1.+4.8*excess),1.);
}
