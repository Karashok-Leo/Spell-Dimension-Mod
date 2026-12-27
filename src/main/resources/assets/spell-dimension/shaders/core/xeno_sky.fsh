#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 InverseClip;
uniform vec2 Phase;
in vec2 uv;
out vec4 fragColor;

#moj_import <spell-dimension:xeno_aperture.glsl>

uniform vec3 SkyRay;
uniform vec3 Wide;
uniform vec3 High;
// Directional sky atlas, independent of camera translation.
vec3 skyFrame(vec3 v) {
    return vec3(dot(v,Wide),dot(v,High),dot(v,SkyRay));
}
const float TAU = 6.2831853;

const vec3 haze = vec3(.152,.067,.278);
const vec3 vault = vec3(440.,119.,350.);

float sparks(vec2 p,float density) {
    vec3 rnd=dice(floor(p));
    if (rnd.z>density) {
        return 0.;
    }
    vec2 d=abs(fract(p)-.5-.68*(rnd.xy-.5));
    float intensity=.54+.44*sin(3.*time+73.*rnd.x);
    float sz=.041+.041*rnd.x;

    return intensity*(glow(length(d),sz)+.32*glow(d.x,.019)*glow(d.y,.21));
}

float fault(float x) {
    return 8.4*sin(x*.043)+3.9*sin(.131*x)+1.7*sin(x*.27);
}

// The broad fault and its stars share the orientation of the central opening.
// The ellipsoid is solely a parameterization of a unit direction on the sky.
vec3 firmament(vec3 ray) {
    vec3 sky=normalize(skyFrame(ray).xzy/vault);
    vec2 angles=vec2(atan(sky.z,sky.x+.000001),asin(clamp(sky.y,-1.,1.)));
    vec2 p=sky.xz*vault.xz;
    float x=p.x;
    float center=p.y-fault(x);
    float aperture=smoothstep(.02,.94,Phase.y);
    float weather=fbm(p*.015+vec2(-.13*time,.07*time));
    float chip=fbm(p*vec2(.089,.031)+vec2(.22*time,.05*time));
    // Soft, broken coronal strands seeded around the same short incision.
    float split=length(vec2(max(0.,abs(x)-29.),center))-(6.+6.*fbm(p*.015))*aperture;
    float turb=fbm(p*.032+vec2(weather*3.,.19*time));
    float vein=split+max(0.,split)*.29*(noise(p*.032)-.5);
    vec3 skyCol=ink+vec3(.065,.027,.128)*weather;
    skyCol+=mix(indigo,orchid,turb)*(.33*sq(weather)+.44*sq(turb))*glow(vein,127.);
    skyCol+=indigo*.21*sq(fbm(p*.046+turb*4.));
    vec2 stars=angles/TAU;
    skyCol+=vec3(.81,.66,1.)*(sparks(stars*155.,.045)*.52);
    float eb=glow(vein,21.);
    float filo=abs(vein-6.*sin(.053*x+time*.43)-3.-12.*(turb-.5));
    float fissure=abs(sin(vein*.22+chip*7.4+.42*time));
    float fume=smoothstep(.31,.79,turb);
    vec3 lip=mix(indigo*.44+violet*.6,orchid,.06+.58*chip);
    vec3 plasma=lip*(eb*(.39+fume)+glow(vein,4.1)*.84);
    plasma+=violet*glow(filo,1.3)*(.36+weather);
    plasma+=ivory*glow(vein,.86)*(.43+chip);
    plasma+=lip*glow(fissure,.13)*glow(vein-9.,34.)*(.22+fume);
    plasma+=ivory*.28*glow(vein,12.)*glow(time-1.15-.002*abs(x),.28);

    // Broad receding strata echo the tear.
    float streak=glow(sin(.085*vein + 4.*turb - 1.65*time),.19);
    skyCol+=plasma*aperture*.11*fume + streak*glow(vein,64.)*lip*fume*.22;
    skyCol*=1.-.48*glow(split+8.,9.)*aperture;
    float horizon=smoothstep(-.055,.27,ray.y);
    return mix(haze,skyCol,horizon);
}

// Folded auroras are part of the same panorama. Place their roots around
// the tear in sky coordinates so flying cannot expose a cut-off top edge.
vec4 curtains(vec3 ray) {
    vec3 light=vec3(0.);
    float density=0.;
    float lateral=max(.0001,length(ray.xz));
    vec2 dir=ray.xz/lateral;
    vec2 right=vec2(dir.y,-dir.x);
    for (int i=0;i<10;i++) {
        float order=floor(float(i)*.5);
        float side=i%2==0 ? -1. : 1.;
        float x=side*(58.+order*64.+sq(order)*1.5);
        float seed=1.77*float(i);
        float ceiling=vault.y*sqrt(1.-sq(x/vault.x));
        vec2 rel=vec2(x,fault(x)+21.*sin(seed*3.4+1.9)-78.);
        ceiling+=30.;
        float along=dot(rel,dir);
        float across=dot(rel,right);
        if (abs(across)>48. || along< -48.) {
            continue;
        }
        float reach=(115.+31.*sq(sin(seed+4.)))*smoothstep(.05,.94,Phase.y);
        float h=ceiling-ray.y*max(0.,along)/lateral;
        if (h< -48./lateral || h>reach+48./lateral) {
            continue;
        }
        for (int j=0;j<2;j++) {
            float layer=float(j);
            float a=seed+layer*3.72;
            float span=22.+7.5*cos(a);
            float y=clamp(h,0.,reach);
            float u=0.,dist=0.,facing=0.;
            // Iterate the local plane with the bent central axis.
            for (int pass=0;pass<3;pass++) {
                float bend=.041*y+a+time*.93;
                vec2 shift=vec2(sin(bend),cos(bend*.83))*min(12.,.24*y);
                vec2 tangent=vec2(cos(.047*y+a+.43*time),sin(.047*y+a+.43*time));
                facing=dot(tangent,right);
                float crossRay=across+dot(shift,right);
                u=-crossRay*facing/(.15+.85*sq(facing));
                dist=(along+dot(shift+tangent*u,dir))/lateral;
                y=clamp(ceiling-dist*ray.y,0.,reach);
            }
            if (dist<0. || reach<1.) {
                continue;
            }
            float fall=ceiling-dist*ray.y;
            if (fall<0. || fall>reach+5.) {
                continue;
            }
            float bend=.041*y+a+time*.93;
            vec2 shift=vec2(sin(bend),cos(bend*.83))*min(12.,.24*y);
            float gap=abs(across+dot(shift,right)+u*facing);
            float body=glow(gap,3.5)*smoothstep(2.,14.,dist);
            float v=fall/reach;
            float w=u/span+.14*sin(fall*.082+time+a);
            float fade=(1.-smoothstep(.45,1.18,abs(w)))*body;
            if (fade<.002) {
                continue;
            }
            float thread=w*9.+sin(w*4.8+fall*.063-.86*time);
            float flow=noise(vec2(thread+a,fall*.035-.93*time));
            float silk=noise(vec2(thread*3.,fall*.031-1.27*time));
            float trail=1.-smoothstep(.49+.43*flow,1.03,v);
            float cord=glow(abs(w)-.66,.043)*glow(flow-.63,.31);
            vec3 color=mix(indigo,orchid,.06+.56*sq(cos(a+v*2.+.36*time)));
            vec3 weave=color*(.16+.8*sq(flow)+.52*sq(silk))+.44*violet*cord;
            weave+=ivory*.34*glow(silk-.93,.072)*flow;
            float weight=fade*trail*smoothstep(0.,4.,fall)*(.56+.36*abs(facing));
            light+=weight*weave;
            density+=weight*.37;
        }
    }
    return vec4(light,sat(density));
}

vec3 skybox(vec3 background,vec3 rd) {
    float luma = dot(background,vec3(.24,.65,.11));
    vec3 cloud = background*vec3(.14,.13,.23)+vec3(.14,.12,.18)*luma*luma;
    vec3 color=mix(background,firmament(rd)+cloud,Phase.y);
    vec4 sheet=curtains(rd)*(.32*Phase.y)*smoothstep(-.02,.12,rd.y);
    color=color*(1.-sheet.a)+sheet.rgb;
    return color;
}

void main() {
    float z = texture(Depth,uv).r;
    vec4 view = InverseClip*vec4(uv*2.-1.,z*2.-1.,1.);
    if (z<SKY_DEPTH) {
        // A single encounter-wide grade survives the sealed interval.
        vec3 scene = texture(Scene,uv).rgb;
        float lit = dot(scene,vec3(.26,.58,.16));
        vec3 tint = mix(scene*vec3(.79,.61,.89),vec3(.67,.54,.92)*lit,.43)+ink;
        float fog = smoothstep(91.,251.,length(view.xyz/view.w));
        fragColor = vec4(mix(scene,mix(tint,haze+.16*scene,fog),Phase.y),1.);
        return;
    }
    vec3 rd = normalize(view.xyz);
    vec3 color = skybox(texture(Scene,uv).rgb,rd);
    fragColor = toneMap(color);
}
