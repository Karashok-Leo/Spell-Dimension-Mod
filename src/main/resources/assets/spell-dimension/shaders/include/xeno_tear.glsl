// A single cut through z = 0 in the moving door frame. Only the opening
// occludes things. Light and refraction outside it never write a depth.
struct Tear {
    float distance;
    vec2 point;
    float cover;
    float reveal;
    vec3 light;
    vec3 bend;
};

// Piecewise linear fractures keep their corners as the lips slide apart.
float fracture(float x, float seed) {
    float i = floor(x);
    return mix(hash(vec2(i,seed)),hash(vec2(i+1.,seed)),fract(x))-.5;
}

// At grazing incidence the plane projects to a line. Find the point of
// closest approach to its centre in the plane, then resolve the transverse
// glint in pixel units. This still works for rays parallel to the cut.
void glint(inout Tear cut, vec3 camera, vec3 ray, vec2 span, float depth, float pixel, float weight) {
    vec2 r = ray.xy/span;
    float t = -dot(camera.xy/span,r)/max(1.e-10,dot(r,r));
    if (t<=0. || t>=depth) {
        return;
    }
    vec3 q = camera+t*ray;
    vec2 across = q.xy/span;
    float u = dot(across,normalize(vec2(-r.y,r.x)));
    float z = q.z/Door.y;
    if (abs(u)>1.23 || abs(z)>.94) {
        return;
    }
    float taper = (1.-smoothstep(.54,1.2,abs(u)))*weight;
    float wave = noise(vec2(u*5.-time,.67*time));
    float d = z-.024*fracture(u*9.+time,4.)-.014*(wave-.5);
    float width = max(.009,.92*pixel*t/Door.y);
    float core = glow(d,width);
    float wisp = glow(abs(d)-(.034+.092*wave)*taper,1.28*width)*wave;
    cut.distance = t;
    // Two diffuse banks shear in opposite directions. Neither bank
    // contributes depth, even for rays travelling exactly along the cut.
    float side = smoothstep(-.09,.09,d);
    float mist = fbm(vec2(u*4.6-time*.33,z*4.9+time*.27));
    float eddy = noise(vec2(9.*u+time*.54,7.*d-time*.67)+2.8*mist);
    float density = glow(d+.13*(mist-.5),mix(.19,.36,side))*(.21+.79*eddy);
    vec3 hue = mix(indigo,orchid,.17+.36*side);
    cut.light += taper*(ivory*core*(.24+.48*wave)+violet*(.48*wisp+.28*glow(d,.078))
                  + hue*density*(.31+.66*mist));
    cut.bend.z += Door.y*taper*(glow(d,.32)*(.72*d+.11*(wave-.5))+.36*density*(eddy-.49));
    cut.bend.xy += span*taper*density*vec2(.085*(mist-.4),.18*(eddy-.57));
}

Tear slit(vec3 camera, vec3 ray, float depth, float pixel) {
    Tear cut = Tear(depth,vec2(0.),0.,0.,vec3(0.),vec3(0.));
    float open = Phase.y;
    float grow = smoothstep(0.,.68,open);
    vec2 span = Door.xy*vec2(grow,open);
    float strength = smoothstep(0.,.16,open);
    vec2 outside = max(abs(camera.xy)-span,vec2(0.));
    float view = abs(camera.z)/max(.001,length(vec3(outside,camera.z)));
    float face = smoothstep(.007,.15,view);
    float grazing = 1.-smoothstep(.06,.32,view);
    if (grazing>0.) {
        glint(cut,camera,ray,span,depth,pixel,strength*grazing);
    }
    if (face<=0. || camera.z*ray.z>=0.) {
        return cut;
    }
    float t = -camera.z/ray.z;
    if (t>=depth) {
        return cut;
    }
    vec2 p = camera.xy+t*ray.xy;
    float x = p.x/span.x;
    if (abs(x)>1.36 || abs(p.y)>Door.y*2.3) {
        return cut;
    }

    float centre = .12*sin(3.6*x+.87*time)+.15*x*sin(1.42*time)
                 + .24*fracture(5.7*x+.19*time,9.)+.087*fracture(18.*x,11.);
    float y = p.y/Door.y-open*centre;
    float side = y<0. ? -1. : 1.;
    float flow = x*6.7-side*.86*time;
    float grain = noise(vec2(flow,side*3.1+.38*time));
    float chips = .29*fracture(x*9.+.36*time,side)+.145*fracture(x*25.-.46*time,8.+side)
                + .055*fracture(x*63.,13.+side);
    float pulse = Door.z*fall((abs(x)-.34)*4.)+.63*Phase.z*fall(3.*x);
    float arch = max(0.,1.-pow(abs(x),1.56));
    float width = arch*(.88+.053*sin(2.76*time+side)+.074*Phase.z)
                + sqrt(arch)*(chips+.104*pulse*sin(15.*x-time*6.));
    float d = abs(y)-open*max(0.,width)+max(0.,abs(x)-1.)*3.;
    // The moving lips surround the arm rig's clear ellipse.
    if (Radii.x<=0.) {
        float throat = (length(p/(span*ClearRatio))-1.)*open;
        float blend = max(.0,.13-abs(d-throat));
        d = min(d,throat)-blend*blend/.52;
    }
    if (d>.86) {
        return cut;
    }
    float aa = clamp(pixel*t/Door.y,.005,.064);
    float opacity = face*strength;
    cut.distance = t;
    cut.point = p;
    cut.cover = opacity*(1.-smoothstep(-aa,aa,d));
    cut.reveal = opacity*(1.-smoothstep(-.13,-aa,d));

    // Pull the background towards each lip and shear it along the cut.
    // The short hairs split off the main edge and fray towards its tips.
    float strand = noise(vec2(1.7*flow,4.*d+side+.57*time));
    float stress = opacity*(1.-smoothstep(.69,.86,d))*(1.-smoothstep(1.,1.29,abs(x)));
    float lens = stress*glow(d-.055,.38)*smoothstep(-.04,.09,d);
    float curl = sin(11.*x + 4.*grain + time*2.7 + 7.*d);
    cut.bend.xy += Door.y*lens*vec2(.17*(grain-.5)+.21*x+.12*curl,.29*clamp(y*8.,-1.,1.)*(.62+strand+.19*curl));
    float tip = abs(d-.082-.24*grain+.10*strand);
    float filament = glow(tip,.009+aa)*smoothstep(.26,.83,strand);
    float hot = smoothstep(.29,.82,.46*grain+.54*strand);
    vec3 hue = mix(indigo,orchid,.16+.32*grain);
    // An uneven secondary rim recedes into the cavity. Send a pressure
    // front out from the centre without whitening the whole silhouette.
    float surge = sq(.5+.5*cos(4.3*time-10.*abs(x)+1.2*grain));
    float inner = glow(d+.13+.06*grain,.032+aa);
    cut.light += stress*open*(indigo+.29*orchid)*inner*(.18+.68*surge)*strand;
    float luminosity = (ray.z<0. ? 1. : .61)*(.87+.34*surge);
    cut.light += stress*(luminosity*(hue*(.62*filament+glow(d,.15)*(.12+.38*strand))
               + violet*glow(d,.036+aa)*(.32+.96*hot)
               + ivory*glow(d,.009+aa)*(.08+1.08*hot))
               + glow(d,.19)*frost*.43*pulse);
    return cut;
}

// Trace the transmitted ray past the cut. Distant dust moves against the
// near filaments as the camera translates. No end cap or return surface.
vec3 abyss(vec2 point, vec3 ray) {
    vec2 slope = ray.xy/max(.16,abs(ray.z));
    vec2 origin = point/Door.y;
    vec2 near = origin+.86*slope;
    vec2 far = origin*.21+1.73*slope;
    float dust = fbm(far*2.2+vec2(.08,-.054)*time);
    float plume = fbm(vec2(.71*near.x,2.14*near.y+.44*near.x)+dust*1.9-.16*time);
    float wisps = glow(plume-.61,.044)*smoothstep(.34,.81,dust);
    vec2 seam = origin+.39*slope;
    float folds = fbm(seam*vec2(2.,3.)+.58*plume+vec2(.19,-.23)*time);
    float curl = glow(folds-.58,.046)*smoothstep(.3,.82,plume);
    float throat = smoothstep(.21,.94,abs(seam.y)+.15*abs(seam.x));
    vec3 voidColor = ink*.61+indigo*(.13*sq(dust)+.26*wisps)+purple*.28*sq(plume)*dust;
    voidColor += throat*curl*mix(indigo,orchid,.27*dust)*(.34+.19*sin(4.*time+near.x));
    vec2 grid = far*18.;
    vec3 seed = dice(floor(grid));
    float star = glow(length(fract(grid)-.16-.68*seed.xy),.047+.048*seed.z);
    return voidColor+ivory*star*smoothstep(.77,.98,seed.z)*(.31+.35*dust);
}
