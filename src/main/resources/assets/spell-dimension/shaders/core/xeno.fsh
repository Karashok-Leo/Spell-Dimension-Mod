#version 150
uniform sampler2D Scene;
uniform sampler2D Depth;
uniform sampler2D Body;
uniform sampler2D SkinDepth;
uniform vec4 Cast; // drawn fraction, palm emitter, ticks from ignition, ticks from release
uniform vec3 CutA;
uniform vec3 Palm;
uniform sampler2D Surface;
uniform vec3 Offset;
uniform float HeightBias;
uniform vec2 ClearRatio;
uniform vec3 CutC;
uniform mat4 InverseClip;
uniform vec3 Camera;
uniform float Sky;
uniform vec3 Eye;
uniform float HandScale;
uniform vec2 Gaze;
uniform float Crush;
uniform float Veil;
uniform float Interior;
uniform vec3 Mouth;
uniform vec3 Hem;
uniform vec3 Elbow;
uniform vec3 Aim;
uniform vec3 Source;
uniform vec3 DragA;
uniform vec4 DragB; // control, fade
uniform vec3 DragC;
uniform vec4 Spell; // lid, blade travel (negative when idle), radial wave, travel ticks
uniform vec4 Phase;  // time, opening, focus, emission
uniform vec3 Strike; // ticks since contact, warning, radius
in vec2 uv;
out vec4 fragColor;

uniform vec3 Normal;
uniform vec3 Right;
uniform vec3 Radii;
uniform vec3 Door; // half spans, crossing pressure

#moj_import <spell-dimension:xeno_aperture.glsl>
#moj_import <spell-dimension:xeno_eye.glsl>

uniform int TrailSamples;
uniform mat4 Trail0, Trail1, Trail2, Trail3, Trail4;

float track(vec2 p, mat4 trail) {
    if (trail == mat4(0.)) {
        return 1.e4;
    }
    vec2 a = trail[0].xy;
    float best = 1.e4;
    for (int j=1; j<TrailSamples; ++j) {
        vec4 pair = trail[j/2];
        vec2 b = j%2==0 ? pair.xy : pair.zw;
        vec2 v = b-a;
        vec2 delta = p-a-v*clamp(dot(p-a,v)/max(.0001,dot(v,v)),0.,1.);
        best = min(best,dot(delta,delta));
        a = b;
    }
    return best;
}

vec3 furrows(vec3 color, vec3 p) {
    if (DragB.w<=0.) {
        return color;
    }
    vec3 lo = min(min(DragA,DragB.xyz),DragC)-vec3(15.,3.,15.);
    vec3 hi = max(max(DragA,DragB.xyz),DragC)+vec3(15.,3.,15.);
    if (any(lessThan(p,lo)) || any(greaterThan(p,hi))) {
        return color;
    }
    float dist = min(track(p.xz,Trail0), min(track(p.xz,Trail1), track(p.xz,Trail2)));
    dist = min(dist,min(track(p.xz,Trail3),track(p.xz,Trail4)));
    if (dist>4.) {
        return color;
    }
    float dust = fbm(p.xz*1.8+time*.43);
    float d = sqrt(dist)+.24*(dust-.5);
    float fade = DragB.w*(1.-smoothstep(1.,2.,d));
    return mix(color,ink,fade*fall(d*1.5)) + fade*(purple*fall(2.8*d)+frost*.34*fall(10.*d))*(.37+dust);
}

vec3 ground(vec3 color, vec3 p) {
    color = furrows(color,p);
    vec3 d = p-Aim;
    float dist = length(d.xz);
    float w = Strike.y;
    float dt = Strike.x;
    if (w>0. && abs(d.y)<2.5 && dist<Strike.z+3.) {
        float gap = abs(dist-Strike.z);
        float pulse = .59+.31*sin(time*12.)+.36*w;
        float sweep = fall((dist-Strike.z*(1.-w))*3.);
        float k = pulse * smoothstep(0.,.15,w) * (1.-smoothstep(1.25,2.5,abs(d.y)));
        color += k*(vec3(.83,.08,.92)*(fall(gap*2.)+.45*sweep+.10*step(dist,Strike.z))+frost*fall(gap*7.));
    }
    if (dt>=0. && dt<20.) {
        float u = dt/20.;
        float wave = sqrt(min(1.,(dt+1.)/(Spell.w+1.)));
        float x = dist-Strike.z*mix(2.25*sqrt(u),wave,Spell.z);
        if (Spell.z>0. && abs(x)<4.) {
            float plume = fbm(d.xz*.57-time*.68);
            float crest = x + 1.42*(plume-.5);
            color = mix(color,ink,fall(crest*.63)*exp(-abs(d.y)*.78)*(1.-u)*.9);
            color += purple*fall(crest*2.2)*exp(-abs(d.y)*.41)*plume*2.*(1.-u);
        }
        color += (purple*fall(x*.82)+frost*fall(x*2.6))*(1.-u)*exp(-abs(d.y)*.47)*1.85;
        color += purple*exp(-u*6.)*exp(-length(d)*.1)*1.3;
    }
    if (Cast.y>.5 && Phase.w>0.) {
        float u = fract(max(0.,Cast.z)/8.);
        float radius = (Strike.z+8.)*sqrt(u);
        float plume = noise(d.xz*1.3-time*2.3);
        float ring = fall((dist-radius+.86*plume)*1.8);
        color += smoothstep(.8,5.,length(Camera-Aim))*.52*Phase.w*(purple+frost*.52)*ring*exp(-.46*abs(d.y))*(1.-u)*1.7;
    }
    if (Phase.w>0.) {
        color += (purple+frost*.44)*fall(length(d)*.32)*Phase.w*.58*smoothstep(.8,5.,length(Camera-Aim));
    }
    return color;
}

float elevation(vec2 p) {
    ivec2 size=textureSize(Surface,0);
    ivec2 cell=ivec2(floor(p+Offset.xz))+size/2;
    if (any(lessThan(cell,ivec2(0))) || any(greaterThanEqual(cell,size))) {
        return -HeightBias;
    }
    vec2 code=floor(texelFetch(Surface,cell,0).rg*255.+.5);
    return dot(code,vec2(1.,256.))-HeightBias-Offset.y;
}

#moj_import <spell-dimension:xeno_tear.glsl>

vec3 portal(vec3 color, Tear cut, mat3 frame, vec3 ray, inout float depth) {
    if (cut.cover<=0.) {
        return color;
    }
    float sceneDepth = depth;
    if (cut.cover>.5) {
        depth = cut.distance;
    }
    color = mix(color,abyss(cut.point,ray),cut.cover);
    // Both sides see the same void. Only front-facing rays crossing
    // strictly inside the torn contour can see the recessed globe.
    if (ray.z>=0. || cut.reveal<=0. || Radii.x<=0.) {
        return color;
    }

    // The front ray can see the short path between cornea and lips
    // even when it misses the sphere. Keep the back face opaque.
    if (Phase.w>0. && Sky<.5) {
        float throat = max(0.,dot(Mouth-Source,Normal)) / max(.035,-ray.z);
        depth = min(sceneDepth,cut.distance+throat*cut.reveal);
    }

    // Starting at the opening stabilizes the near root at long range.
    vec3 oc = (vec3(cut.point,0.)-(Eye-Mouth)*frame)/Radii;
    vec3 d = ray/Radii;
    float k = dot(d,d), b = dot(oc,d);
    float disc = b*b-k*(dot(oc,oc)-1.);
    if (disc<=0.) {
        return color;
    }
    float t = (-b-sqrt(disc))/k;
    if (t<=0. || cut.distance+t>=sceneDepth) {
        return color;
    }
    vec3 surface = oc+t*d;

    // Rotate the iris on the ellipsoid. Its pole is exactly the tracked
    // pupil used as the server's beam origin.
    vec2 gaze = Gaze/Radii.xy;
    vec3 pole = vec3(gaze,sqrt(max(0.,1.-dot(gaze,gaze))));
    vec3 tangent = normalize(vec3(pole.z,0.,-pole.x));
    vec2 st = vec2(dot(surface,tangent),dot(surface,cross(pole,tangent)))*vec2(3.91,2.64);
    float facing = dot(surface,pole);
    float edge = smoothstep(0.,.012,disc/k);
    float shimmer = pow(max(0.,dot(surface,normalize(vec3(-.37,.56,.79)))),9.);
    vec3 sclera = ink+purple*(.024+.083*shimmer+.07*fbm(st*2.+time*.26));
    // Keep the limb of the globe visible at grazing angles. Only the
    // front cap carries the iris. Its reflection follows the true normal.
    vec3 n = normalize(surface/Radii);
    float rim = pow(1.-clamp(dot(n,-ray),0.,1.),3.);
    vec3 face = mix(sclera,iris(sclera,st),smoothstep(.01,.26,facing));
    float glint = pow(max(0.,dot(reflect(ray,n),normalize(vec3(-.47,.63,.76)))),52.);
    face += violet*rim*(.22+.29*shimmer) + ivory*.52*glint;
    if (Sky<.5) {
        face = eyelids(face,surface.xy,Spell.x);
    }
    float reveal = cut.reveal*edge;
    if (reveal>.5) {
        depth = cut.distance+t;
    }
    return mix(color,face,reveal);
}

// March only through the shoulder mist, along the same upper arm as the mesh.
// Integrating on both sides of the skin lets eddies wrap around its edge
// while the fingers and solid terrain still occlude the far side.
vec3 shroud(vec3 scene, vec4 skin, vec3 rd, float depth, float skinDepth) {
    // Mouth -> upper-arm midpoint -> elbow. Bound the swept volume
    // in the fixed door frame, then integrate along the bent centreline.
    mat3 frame = mat3(Right,Normal,cross(Right,Normal));
    vec3 eye = (Camera-Mouth)*frame, ray = rd*frame;
    vec3 h = (Hem-Mouth)*frame, e = (Elbow-Mouth)*frame;
    vec3 upper = e-h;
    vec3 inv = 1./mix(ray,vec3(1.e-6),lessThan(abs(ray),vec3(1.e-6)));
    vec3 lo = min(min(h,e),vec3(0.))-vec3(29.,16.,17.);
    vec3 hi = max(max(h,e),vec3(0.))+vec3(29.,16.,17.);
    lo.y = 0.;
    vec3 a = (lo-eye)*inv;
    vec3 b = (hi-eye)*inv;
    vec3 entry = min(a,b), leave = max(a,b);
    float start = max(0.,max(entry.x,max(entry.y,entry.z)));
    float end = min(depth,min(leave.x,min(leave.y,leave.z)));
    if (end <= start) {
        return scene*(1.-skin.a)+skin.rgb;
    }
    int samples = int(clamp(ceil((end-start)*.86),8.,56.));
    float stepSize = (end-start)/float(samples);
    vec3 light = vec3(0.);
    float transmission = 1., toSkin = 1.;
    for (int i=0; i<samples; ++i) {
        float t = start+(float(i)+.5)*stepSize;
        vec3 p = eye+t*ray;
        float u = sat(dot(p,h)/max(.01,dot(h,h)));
        float v = sat(dot(p-h,upper)/max(.01,dot(upper,upper)));
        vec3 d1 = p-u*h, d2 = p-h-v*upper;
        float blend = smoothstep(-24.,24.,dot(d1,d1)-dot(d2,d2));
        float drop = mix(length(h)*u,length(h)+length(upper)*v,blend);
        vec3 delta = mix(d1,d2,blend);
        float spread = smoothstep(0.,14.,drop);
        vec2 q = delta.xz + delta.y*vec2(.26,.47);
        vec2 size = vec2(22.-11.*spread,4.6+6.4*spread);
        float r = length(vec3(delta.xz/size,delta.y/11.));
        if (r>1.34) {
            continue;
        }
        float drift = drop*.097-.71*time;
        vec2 curl = vec2(noise(q*.112+drift*.63),noise(q.yx*.16-drift*.65))-.5;
        vec2 w = q+curl*(3.+6.*spread);
        float billow = noise(w*.19+vec2(.13,1.)*drift);
        float strand = noise(vec2(w.x*.48+w.y*.095,drift*1.18+.045*w.y)+billow);
        // Larger swirls are coherent through the sheet's thickness, so the
        // descending folds survive integration even against a dark sky.
        vec2 folds = vec2(.24*q.x+.034*q.y,drift)+curl*.53+billow*.26;
        float plume = noise(folds+noise(folds*1.84)*.87);
        float wisp = noise(folds*vec2(3.4,1.7)+plume*1.6);
        float edge = .52*length(w/size)+.48*r+.4*(billow-.5)+.64*(plume-.5);
        float cloud = (1.-smoothstep(.31,1.18,edge))*(1.-smoothstep(1.,1.34,r));
        float fringe = 1.-smoothstep(.36,1.24,v+.23*(plume-.5));
        float mass = cloud*fringe*smoothstep(0.,2.8,p.y)*(.14+.73*billow+.84*strand+.42*wisp);
        float opacity = 1.-exp(-.166*stepSize*mass*Veil);
        float scatter = smoothstep(.38,.89,plume)*(.21+.79*wisp);
        vec3 smoke = ink + vec3(.06,.023,.144)*sq(billow)
                   + vec3(.22,.091,.48)*scatter*(.45+.55*smoothstep(.2,.85,edge));
        float front = sat((skinDepth-t)/stepSize+.5);
        light += transmission*opacity*smoke*(1.-skin.a*(1.-front));
        toSkin *= 1.-opacity*front;
        transmission *= 1.-opacity;
    }
    return light + scene*(1.-skin.a)*transmission + skin.rgb*toSkin;
}

// Warped Voronoi boundaries form two branching scales of broken basalt.
// The same XZ phase flows continuously over changes in elevation.
float seam(vec2 p) {
    vec2 id=floor(p),f=fract(p);
    float a=8.,b=8.;
    for (int i=-1;i<=1;i++) {
        for (int j=-1;j<=1;j++) {
            vec2 g=vec2(i,j);
            vec2 d=g+.12+.76*dice(g+id).xy-f;
            float l=dot(d,d);
            b=min(max(l,a),b);
            a=min(a,l);
        }
    }
    return sqrt(b)-sqrt(a);
}

vec3 domain(vec3 src,vec3 pos,float side,float footprint) {
    vec2 p=pos.xz;
    float r=length(p);
    if (r>=160.) {
        return src;
    }
    float g=elevation(p);
    float exposed=smoothstep(-3.,-.1,pos.y-g) * (1.-smoothstep(.8,3.,pos.y-g));
    float front=1.-smoothstep(140.,160.,r);
    vec3 col=src;
    if (front>.001 && exposed>0.) {
        float drift=fbm(p*.089+vec2(.2*time,.06*time));
        float phase=(r-11.5*time+2.8*drift+1.6*sin(p.y*.24+p.x*.07))/31.;
        float arc=fract(phase)-.5;
        float crest=glow(arc,.031+.016*drift);
        float wakeLine=glow(arc+.084,.018);
        float tide=glow(arc+.2,.205);
        vec2 warp=vec2(fbm(p*.19),fbm(7.-p*.15));
        vec2 v=p+3.7*warp+vec2(.45*drift);
        float rupture=seam(v/14.);
        float thin=seam(v/5.3);
        float e=min(.061,footprint*.042);
        float crack=glow(rupture,.027+e)*(.027/(.027+e));
        crack+=.58*glow(thin,.046+e)*glow(rupture,.126);
        float pulse=.33+.58*sq(cos(time*1.79-r*.139+warp.x*3.))+.4*crest;
        vec3 flow=mix(vec3(.37,.19,.98),orchid,.76*sq(sin(.075*p.y+drift*2.+time*.37)));
        vec3 vein=flow*(crack+.4*glow(rupture,.11))*pulse;

        vec3 reflected=flow*(.24*glow(arc,.129)+.69*crest+.2*wakeLine);
        reflected+=ivory*crest*.27*drift;
        float local=Phase.y*front*exposed*(.16+.84*side);
        col+=local*((vein*.17+reflected*.15)-.078*src*tide);
    }
    return col;
}

// Minimize over two finite intervals. If the closest point on the
// infinite sight line lies outside the view, project its endpoint back
// onto the stroke. Cross products avoid 1-cos^2 cancellation on axis.
vec2 closest(vec3 rd, float near, float far, vec3 a, vec3 b) {
    vec3 axis = b-a;
    float len = max(.00001,length(axis));
    vec3 dir = axis/len;
    vec3 p = Camera-a;
    vec3 n = cross(dir,rd);
    float s = clamp(dot(cross(p,rd),n)/max(1.e-12,dot(n,n)),0.,len);
    float t = clamp(dot(dir*s-p,rd),min(near,far),far);
    s = clamp(dot(p+rd*t,dir),0.,len);
    return vec2(length(p+rd*t-dir*s),s/len);
}

vec2 segment(vec3 rd, float depth, vec3 a, vec3 b) {
    return closest(rd,.08,depth,a,b);
}

float radial(vec3 p, vec3 ray, float depth) {
    vec3 delta = p-Camera;
    float t = clamp(dot(delta,ray),min(.12,depth),depth);
    return length(delta-ray*t);
}

// A rotating emission disc in the actual palm plane. The separate radial
// component keeps the flare visible even when the disc is seen edge-on.
vec3 throat(vec3 color, vec3 rd, float depth) {
    float heat = Phase.z*smoothstep(.6,4.,length(Source-Camera));
    float glowRadius = radial(Source + Palm*.45,rd,depth);
    float ignition = glow(Cast.z-1.,2.2);
    color += heat*(purple*.71+frost*(.16+ignition)) * fall(glowRadius*.47);
    float facing = dot(Palm,rd);
    if (abs(facing)<.001) {
        return color;
    }
    float dist = dot(Source-Camera,Palm)/facing;
    if (dist<0. || dist>depth+.13) {
        return color;
    }
    vec3 side = normalize(cross(Palm, abs(Palm.x)>.96 ? vec3(0,0,-1) : vec3(1,0,0)));
    vec3 v = Camera+rd*dist-Source;
    vec2 q = vec2(dot(v,side),dot(v,cross(Palm,side)));
    float r = length(q);
    if (r>6.) {
        return color;
    }
    float a = atan(q.y,q.x+.00001) + .87*r - time*3.3;
    float plume = fbm(vec2(cos(a),sin(a))*(1.8+r)+r*1.43+time*.67);
    float swirl = pow(.5+.5*cos(4.*a+plume*4.5),3.);
    float trim = 0.;
    for (int i=0;i<3;i++) {
        float u=fract(.87*time+float(i)/3.);
        trim += fall((r-.8-3.95*u)*11.)*sin(3.14159*u);
    }
    float aperture = heat*(1.-smoothstep(2.3,5.55,r))*smoothstep(.01,.16,abs(facing));
    float whirl = (.45+.88*swirl)*(.22+plume);
    color = mix(color, ink, .47*aperture*(1.-swirl));
    color += aperture*(mix(indigo,orchid,plume)*whirl + (purple+.43*frost)*trim*(.33+swirl));
    color += aperture*frost*(1.4+ignition)*glow(r,.34+1.08*heat);
    return color;
}

vec3 beam(vec3 color, vec3 rd, float depth, Tear cut) {
    bool palm = Cast.y > .5;
    if (palm && Phase.z>0.) {
        color = throat(color,rd,depth);
    }
    if (Phase.w<=0.) {
        return color;
    }
    vec3 start = Source;
    float visibility = 1.;
    float transmitted = 0.;
    if (!palm) {
        // Rear views see the beam only after it crosses the portal plane.
        float rise = dot(Aim-Source,Normal);
        float recess = dot(Mouth-Source,Normal);
        if (rise<=recess) {
            return color;
        }
        float root = clamp(recess/max(.0001,rise),0.,1.);
        start = mix(Source,Aim,root);
        float front = smoothstep(0.,.26,dot(Camera-Mouth,Normal));
        transmitted = front*cut.reveal*smoothstep(.002,.09,-dot(rd,Normal));
        start = mix(start,Source,transmitted);
        visibility = 1.-(1.-front)*cut.cover;
    }
    vec3 axis = Aim-start;
    float cameraS = clamp(dot(Camera-start,axis)/max(.0001,dot(axis,axis)),0.,1.);
    float offset = length(Camera-start-cameraS*axis);
    float radius = palm ? 2.12+.096*Strike.z : .42+.04*Strike.z;
    float inside = 1.-smoothstep(.65,1.92,offset/radius);
    float near = mix(.16,3.65*radius,inside);
    vec2 hit = closest(rd,near,depth,start,Aim);
    float d = hit.x, along = hit.y*length(axis);
    vec3 point = start+axis*hit.y;
    float z = dot(point-Camera,rd);
    float view = smoothstep(.02,2.1*radius,z)*smoothstep(-.21,.08,depth-z)
               * smoothstep(0.,near+.21,depth);
    float emergence = 1.;
    if (!palm) {
        emergence = mix(smoothstep(.0,.92,along),1.,transmitted);
    }
    // Limit the immersion cue at the near plane.
    vec3 base = color;
    color += Phase.w * visibility * inside * vec3(.075,.034,.126)
             * smoothstep(.1,.9,depth);
    float power = Phase.w*visibility*view*emergence*(1.-.91*inside)*(1.-smoothstep(6.,12.,d));
    if (power<.0001) {
        return color;
    }
    float wav = fbm(vec2(along*.41-time*5.,d*3.2+time));
    if (palm) {
        float opening = smoothstep(0.,5.8,along);
        float width = (1.55+.53*wav+.096*Strike.z)*power*mix(.34,1.,opening);
        color += power*(purple+frost*.66)*glow(along-1.8,2.15)*glow(d,1.45+.19*along);
        power *= smoothstep(0.,2.75,along);
        float front = sin(along*1.36-time*23.+wav*1.4);
        float fringe = fall((d-width*(1.21+.15*front))*4.);
        float skin = fall((d-width*(1.74+.19*front))*6.);
        color = mix(color,ink,power*.62*fall((d-width*1.37)*1.4));
        color += power*(purple*(.94*fringe+.42*skin+fall(.26*d)) + vec3(.19,.35,.94)*fall(d*.56));
        color += power*frost*(1.-smoothstep(.19*width,width,d))*(1.08+.24*wav);
        float blast = radial(Aim,rd,depth);
        float impact = smoothstep(.0,3.,dot(Aim-Camera,rd))*smoothstep(1.,6.,length(Aim-Camera));
        color += impact*power*(frost+purple)*fall(blast*.33)*(.78+.22*front)*(1.-smoothstep(5.,10.,blast));
        vec3 excess = max(vec3(0.),color-base);
        return min(base,color)+excess/(1.+excess*(.58+1.8*inside));
    }
    float width = (.25+.14*wav+.04*Strike.z)*power;
    float aura = fall(d*2.9)*(.63+.56*wav) + .12*fall(d*1.26);
    vec3 light = power*(purple*aura + frost*(1.-smoothstep(width*.38,width,d))*1.48);
    return color+light/(1.+light*(.46+inside));
}

// Project one straight, tapered blade. Secondary edges trail in the launch
// direction while the central edge keeps the same endpoints as server contact.
vec3 blade(vec3 color, vec3 rd, float depth, vec3 terrain) {
    if (Spell.y<0. || Cast.x<=0. || Strike.x>=18.) {
        return color;
    }
    float fly = Spell.y;
    float flight = fly*(1.34-.34*fly);
    float arc = sin(fly*3.14159);
    vec3 a = mix(CutA,DragA,flight);
    vec3 b = mix(CutC,DragC,flight);
    vec3 tip = mix(a,b,Cast.x);
    vec2 hit = segment(rd,depth,a,tip);
    float taper = max(0.,1.-abs(hit.y*2.-1.));
    float d = hit.x;
    float width = .042+(.39+.62*arc)*sqrt(taper);
    float flash = glow(Cast.w,1.47);
    float fade = 1.-smoothstep(.0,5.,Strike.x);
    float x = d/width;
    color = mix(color,ink,fade*.97*fall(x*.36));
    color += fade*(purple*(1.36*fall(x)+.54*fall(d*.84)+.71*glow(x-1.45,.22))
                + frost*(1.86+flash)*glow(x,.59) + flash*orchid*fall(d*.47));
    if (arc>.001) {
        vec3 travel = normalize(Aim-(CutA+CutC)*.5+vec3(.0001));
        for (int i=1;i<=3;i++) {
            float u = float(i);
            vec3 lag = travel*(.49*u*u*arc);
            vec2 echo = segment(rd,depth,mix(a,b,.061*u)-lag,mix(b,a,.061*u)-lag);
            color += arc*mix(purple,orchid,u*.17)*(.81-.18*u)*glow(echo.x,.16+.12*u);
        }
    }
    if (Cast.w<0.) {
        color += (frost+purple)*fall(radial(Source,rd,depth)*1.25);
    }
    if (Strike.x>=0.) {
        float u = Strike.x/18.;
        vec3 span = b-a;
        vec3 v = terrain-a;
        float r = length(v-span*clamp(dot(v,span)/max(.001,dot(span,span)),0.,1.));
        float rim = r-(Strike.z+10.)*sqrt(u)+.67*(noise(terrain.xz*.89)-.5);
        color = mix(color,ink,.91*(1.-u)*glow(rim+1.65,1.8));
        color += (1.-u)*(purple*1.5*fall(.71*r)+frost*fall(1.7*r)+
                 (orchid*.87+frost*.64)*glow(rim,.62)+purple*.51*glow(rim,2.3));
        color += (purple+frost*.6)*exp(-10.*u)*fall(d*.25);
        // Broken lances of ejecta fan out in the normal plane of the cut.
        // Stagger their lengths, keeping their feet anchored to the impact line.
        if (u<.83) {
            vec3 side = normalize(vec3(-span.z,.0,span.x)+vec3(.0001));
            float burst = sin(3.14159*pow(u/.83,.66));
            float spray = 0.;
            for (int i=0;i<20;i++) {
                vec3 h = dice(vec2(float(i),27.));
                vec3 p = mix(a,b,(float(i)+h.x)/20.);
                vec3 outflow = side*(h.y-.5)*17. + vec3(0.,3.+8.*h.z,0.);
                vec2 streak = segment(rd,depth,p+outflow*u*u,p+outflow*(.86*burst+u*u));
                float width = .04+.24*(1.-streak.y);
                spray += fall(streak.x/width);
            }
            color += burst*spray*(purple+.57*frost);
        }
    }
    return color;
}

vec3 unproject(vec2 coord, float z) {
    vec4 view = InverseClip*vec4(coord*2.-1.,z*2.-1.,1.);
    return view.xyz/view.w;
}

// Scene is the copy made after shader-pack resolve. Reject foreground
// samples, including the two dispersion taps, so walls cannot bleed in.
bool behind(vec2 coord, float distance) {
    float z = texture(Depth,coord).r;
    return z>=SKY_DEPTH || (Sky<.5 && length(unproject(coord,z))>distance);
}

void main() {
    float z = texture(Depth,uv).r;
    vec3 hit = unproject(uv,z);
    float depth = z>=SKY_DEPTH ? 10000. : length(hit);
    vec3 rd = normalize(hit);
    vec3 world = Camera+hit;
    mat3 frame = mat3(Right,cross(Normal,Right),Normal);
    vec3 ray = rd*frame;
    vec3 dx = dFdx(rd), dy = dFdy(rd);
    Tear cut = slit((Camera-Mouth)*frame,ray,depth,length(dy));

    // Project the world-space displacement onto the local ray basis.
    // Keep the original ray and terrain depth for the portal and attacks.
    vec3 color = texture(Scene,uv).rgb;
    float bendSquared = dot(cut.bend,cut.bend);
    vec3 background = hit;
    vec3 tx = dFdx(hit), ty = dFdy(hit);
    if (Sky>.5 && (z<SKY_DEPTH || (cut.cover==0. && dot(cut.light,cut.light)<1.e-12 && bendSquared<1.e-10))) {
        discard;
    }
    if (bendSquared>1.e-10) {
        vec3 bend = frame*cut.bend;
        vec2 size = vec2(textureSize(Scene,0));
        vec2 shift = vec2(dot(bend,cross(dy,rd)),dot(bend,cross(rd,dx)))
                   / (dot(dx,cross(dy,rd))*max(.1,cut.distance)*size);
        shift *= min(1.,.058/max(1.e-6,length(shift)));
        vec2 margin = min(uv,1.-uv);
        shift *= smoothstep(0.,.078,min(margin.x,margin.y));
        vec2 red = uv+shift*1.07;
        vec2 coord = uv+shift;
        vec2 blue = uv+shift*.93;
        if (behind(coord,cut.distance) && behind(red,cut.distance) && behind(blue,cut.distance)) {
            color = vec3(texture(Scene,red).r,texture(Scene,coord).g,texture(Scene,blue).b);
            z = texture(Depth,coord).r;
            // Measure terrain slope at adjacent source texels. Differentiating
            // through a folded image flips normals and speckles the ground.
            coord = (floor(coord*size)+.5)/size;
            background = unproject(coord,z);
            tx = unproject(coord+vec2(1./size.x,0.),textureOffset(Depth,coord,ivec2(1,0)).r)-background;
            ty = unproject(coord+vec2(0.,1./size.y),textureOffset(Depth,coord,ivec2(0,1)).r)-background;
        }
    }
    if (Sky>.5) {
        // Same cut, transmitted ray, spherical iris and dispersion as in
        // world space. Only empty sky can receive the directional projection.
        color = portal(color,cut,frame,ray,depth)+cut.light;
        fragColor = toneMap(color);
        return;
    }
    vec3 N = cross(tx,ty);
    float top = smoothstep(.3,.9,N.y/max(1.e-9,length(N)));
    float footprint = max(length(tx),length(ty));
    if (z<SKY_DEPTH) {
        vec3 pos = Camera+background;
        color = ground(domain(color,pos,top,footprint),pos);
    }
    color = portal(color,cut,frame,ray,depth)+cut.light;
    vec4 body = textureLod(Body,uv,0.);
    vec4 fog = textureLod(Body,uv,3.7);
    float haze = max(0.,fog.a-body.a)*.47*smoothstep(0.,.16,body.a);
    color = mix(color,ink,haze) + fog.rgb*haze;
    float skinDistance=depth;
    // The captured body is part of the resolved scene. Illuminate only
    // surfaces inside the moving cavity and transmit their light through
    // the nearby fingers. The final compression swallows that light.
    if (Crush>=0.) {
        float caught=1.-smoothstep(1.42,2.31,length(world-Source));
        float glowInPalm=caught*(1.-.86*Crush);
        color += glowInPalm*(vec3(.14,.116,.206)+.39*color);
        body *= 1.-.16*glowInPalm;
    }
    if (body.a>.001) {
        float skin = texture(SkinDepth,uv).r;
        vec3 offset = unproject(uv,skin);
        vec3 skinPos = Camera+offset;
        float distance = length(offset);
        if (distance>depth+.02) {
            body = vec4(0.);
        }
        skinDistance=min(depth,distance+.16);
        if (Crush>0.) {
            // A contracting shadow wave on the inner fingers and palm.
            float r = length(skinPos-Source)/HandScale;
            float band = r-(6.5-3.7*Crush);
            float folds = .5+.33*sin(dot(skinPos-Source,vec3(.44,.37,-.34))+time*2.);
            body.rgb *= 1.-.74*Crush*glow(band,1.6);
            body.rgb += body.a*Crush*(purple+.28*frost)*glow(band+folds-.5,.69)*(.24+folds*.65);
        }
        if (Cast.y>.5 && Phase.z>0.) {
            vec3 rel = skinPos-Source;
            float light = glow(length(rel),3.65)*smoothstep(-2.4,-.22,dot(rel,Palm));
            body.rgb += Phase.z*light*body.a*(purple*.88+frost*.39);
        }
    }
    color=Veil>0. ? shroud(color,body,rd,depth,skinDistance) : color*(1.-body.a)+body.rgb;
    if (body.a>.31) {
        depth=skinDistance;
    }
    if (Crush>0.) {
        float core = radial(Source,rd,depth);
        color += Crush*(purple+.34*frost)*glow(core,2.3);
    }
    color = beam(color,rd,depth,cut);
    color = blade(color,rd,depth,world);
    if (Interior>0.) {
        vec2 q = rd.xy*1.65+rd.z*vec2(.42,-.56)+vec2(.13,-.16)*time;
        float plume = fbm(q+fbm(q.yx*1.3-.23*time));
        color = mix(color,ink+vec3(.14,.058,.29)*plume,Interior);
    }
    fragColor = toneMap(color);
}
