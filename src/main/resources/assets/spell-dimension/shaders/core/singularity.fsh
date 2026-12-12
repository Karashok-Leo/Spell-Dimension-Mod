#version 150

uniform sampler2D Scene;
uniform sampler2D Depth;
uniform mat4 Clip;
uniform mat4 InverseClip;
uniform vec3 Center;
uniform vec4 Orbit; // yaw, seconds, phase seed, pixel style
uniform vec4 Phase; // scale, collapse, wave radius, wave progress
in vec2 uv;
out vec4 fragColor;

const float TAU = 6.2831853;
const vec3 ember = vec3(1.0, 0.32, 0.085);
const vec3 ice = vec3(0.41, 0.71, 1.0);

float hash(vec2 p) {
    vec3 q = fract(p.xyx * vec3(.1031, .1030, .0973));
    q += dot(q, q.yzx + 33.33);
    return fract((q.x + q.y) * q.z);
}

float noise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f*f*(3.0-2.0*f);
    return mix(mix(hash(i),hash(i+vec2(1,0)),f.x),
               mix(hash(i+vec2(0,1)),hash(i+vec2(1)),f.x),f.y);
}

vec3 unproject(vec2 st, float depth) {
    vec4 h = InverseClip * vec4(vec3(st, depth) * 2.0 - 1.0, 1.0);
    return h.xyz / h.w;
}

vec2 project(vec3 p) {
    vec4 h = Clip * vec4(p, 1.0);
    return h.xy / max(0.001, h.w) * 0.5 + 0.5;
}

// Reject foreground silhouettes at BOTH ends of a refracted ray.
vec3 deflect(vec2 st, float distance, vec3 original) {
    if (any(lessThan(st, vec2(0))) || any(greaterThan(st, vec2(1)))) return original;
    vec3 hit = unproject(st, texture(Depth, st).r);
    return length(hit) > distance ? texture(Scene, st).rgb : original;
}

// A spiral of shearing filaments. Periodic coordinates avoid a seam at +/- pi.
vec4 plasma(vec2 p, float layer, float facing) {
    bool pixel = Orbit.w > .5;
    float r = length(p);
    if (r < 1.05 || r > 3.42) return vec4(0);
    float theta = atan(p.y, p.x);
    float time = Orbit.y + Phase.y * .36;
    // Separate drift speeds without winding up an ever finer moire pattern.
    float angle = theta - time * 2.35 + r * 2.6 + Orbit.z * TAU;
    vec2 swirl = vec2(cos(angle), sin(angle));
    float fast = theta - time * 4.45 + r * 3.7;
    vec2 eddy = vec2(cos(fast), sin(fast));
    float gas = mix(noise(eddy * 2.3 + layer * .4), noise(swirl * 2.8 + layer * .4), smoothstep(1.25,2.5,r));
    float lane = r + gas * .07 + .031 * sin(theta * 4.0 - time * 5.0 + r * 6.0);
    float threads = noise(vec2(lane * 37.0, 2.0 * swirl.x + swirl.y + r * 3.0));
    float heat = .40 * gas + .39 * threads + .21 * noise(eddy * 5.0 + lane * 16.0);
    float envelope = smoothstep(1.05, 1.28, r) * (1.0-smoothstep(1.65, 3.42, r));
    float density = envelope * smoothstep(.17, .65, heat) * smoothstep(.22,.82,Orbit.y);
    float h = (.38 + heat) * (1.23 - .3 * (r - 1.0)) + .2 * facing + Phase.y * .36;
    vec3 color;
    if (pixel) {
        // Clustered hot tiles separated by interrupted, darker orbital lanes.
        float tile = hash(floor(vec2(lane * 11.0, angle * 4.0)));
        density = floor(clamp(density * 1.6 + envelope * (tile - .5),0.0,1.0) * 4.0) * .25;
        h += .17 * (tile - .5);
        color = h < .42 ? vec3(.19,.075,.24) : h < .64 ? vec3(.60,.14,.17) :
                h < .82 ? vec3(1,.36,.09) : h < 1.02 ? vec3(1,.67,.18) :
                h < 1.20 ? vec3(1,.90,.51) : vec3(1,.99,.88);
    } else {
        color = mix(vec3(.17,.034,.16), ember, smoothstep(.30,.82,h));
        color = mix(color, vec3(1,.77,.36), smoothstep(.68,1.10,h));
        color = mix(color, vec3(1,.985,.87), smoothstep(1.0,1.34,h));
        density = min(1.0, density * 1.42);
    }
    return vec4(color, density);
}

// In units of the horizon radius, approximate a bent path with
// P(t) = q*(1-k*t) + ray*b*(t-1/t)/2. A plane cuts this hyperbola
// at up to two positive roots, giving the direct disk and its lensed image.
void disk(inout vec3 color, vec3 ray, vec3 q, float b, float stopAt,
          mat3 basis, float layer, float weight) {
    float k = .56 / (b*b + .10);
    float dr = dot(ray, basis[2]);
    float qr = dot(q, basis[2]) / b;
    float a = dr - 2.0 * k * qr;
    float m = qr - .056 * layer / b;
    float discriminant = m*m + a*dr;
    if (discriminant < 0.0) return;
    float s = sqrt(discriminant);
    float divisor = abs(a) < .00001 ? .00001 : a;
    vec2 t = (-m + vec2(s, -s)) / divisor;
    for (int i = 0; i < 2; ++i) {
        float root = i == 0 ? max(t.x,t.y) : min(t.x,t.y);
        if (root <= .001) continue;
        float z = .5 * b * (root - 1.0/root);
        if (z > stopAt || abs(z) > 3.5 || z * Phase.x * 2.22 < -dot(Center,ray)) continue;
        vec3 hit = q * (1.0 - k * root) + ray * z;
        vec2 p = vec2(dot(hit,basis[0]), dot(hit,basis[1]));
        float toward = dot(cross(basis[2],hit),ray) / max(.1,length(p));
        vec4 sampleColor = plasma(p, layer, toward);
        color = mix(color, sampleColor.rgb, sampleColor.a * weight);
    }
}

vec3 shock(vec3 original, vec3 ray, vec3 q, float along, float stopAt, float surface) {
    float radius = Phase.z;
    float fade = 1.0 - smoothstep(.48,1.0,Phase.w);
    float b = length(q);
    float z = -sqrt(max(0.0,radius*radius-b*b));
    if (stopAt < z || along + z < 0.0) return original;
    float d = b - radius;
    float angle = atan(q.z,q.x);
    float turbulence = noise(vec2(angle * 8.0, q.y*1.7 - radius));
    float wave = d + .22*(turbulence-.5);
    float shell = exp(-abs(wave)*6.8) + .23*exp(-abs(wave+.54)*5.5);
    float ground = exp(-abs(surface-radius)*3.1);
    float rim = exp(-abs(q.y + z * ray.y)*3.0 - abs(d)*2.3);
    float pulse = exp(-Phase.w*9.0);
    float flash = pulse * (exp(-b*1.35)*3.5 + exp(-abs(q.y)*12.0 - b*.32)*1.6);
    vec3 color = deflect(uv + (uv-project(Center))*.048*shell*fade, along+z, original);
    if (Orbit.w > .5) {
        shell = floor(shell*3.5)*.33;
        flash = floor(flash*5.0)*.2;
        ground = floor(ground*4.0)*.25;
    }
    color *= 1.0 - .38*exp(-abs(wave+.30)*4.0)*fade;
    color += (mix(ice,vec3(1,.83,.48),turbulence)*shell + ice*ground + vec3(1,.62,.3)*rim)*fade;
    return color + vec3(1,.86,.64)*flash;
}

void main() {
    vec3 ray = normalize(unproject(uv,.5));
    float along = dot(Center,ray);
    vec3 q = ray*along - Center;
    float distance = length(q);
    if (along < .001 || distance > max(9.0, Phase.z+1.0)) discard;
    vec3 surface = unproject(uv,texture(Depth,uv).r);
    float stopAt = length(surface)-along;
    if (stopAt < -max(8.0,Phase.z)) discard;
    vec3 color = texture(Scene,uv).rgb;
    bool pixel = Orbit.w > .5;
    if (Phase.z > 0.0) {
        vec3 cell = pixel ? floor(q*8.0+.5)/8.0 : q;
        fragColor = vec4(shock(color,ray,cell,along,stopAt,length(surface-Center)),1.0);
        return;
    }

    float size = max(.002, Phase.x * 2.22);
    float t = Orbit.y;
    float yaw = Orbit.x;
    vec3 forward = vec3(-sin(yaw),0,cos(yaw));
    vec3 side = vec3(forward.z,0,-forward.x);
    vec3 normal = normalize(vec3(0,1,0) + side*(.28+.045*sin(t*1.6)) - forward*.17);
    vec3 axis = normalize(cross(normal,forward));
    mat3 basis = mat3(axis, cross(axis,normal), normal);
    vec3 impact = q;
    // A square grid through the lens center. Trace one ray per cell so the
    // nearest arc does not stretch the texels into long perspective streaks.
    if (pixel) {
        vec3 sight = normalize(Center);
        vec3 up = abs(dot(normal,sight)) > .95 ? axis : normal;
        vec3 u = normalize(cross(up,sight));
        vec3 v = cross(sight,u);
        vec3 plane = ray * (dot(Center,Center) / along) - Center;
        vec2 cell = floor(vec2(dot(plane,u),dot(plane,v)) * 8.0 + .5) / 8.0;
        ray = normalize(Center + u*cell.x + v*cell.y);
        along = dot(Center,ray);
        q = ray*along - Center;
    }
    vec3 local = transpose(basis)*q;
    float b = max(.0001,length(q)/size);
    float front = -sqrt(max(0.0,size*size-dot(q,q)));
    float visible = smoothstep(front,front + (b < 1.0 ? .02 : .42),stopAt);
    float drift = smoothstep(0.0,.45,t) * (1.0-Phase.y);
    float bend = min(.93, 1.65/(b*b+.65) + .48*drift*exp(-distance*.51));
    bend *= 1.0-smoothstep(6.7,9.0,distance);
    if (visible > 0.0) {
        // Keep the scene continuous beyond the pixel-art material itself.
        vec2 displaced = project(Center + impact*(1.0-bend));
        vec3 bent = deflect(displaced, along+front, color);
        float shadow = (1.0-smoothstep(.9,3.8,b)) * .89;
        float veil = exp(-abs(b-1.24)*1.75);
        vec3 lit = bent*(1.0-shadow) + vec3(.11,.055,.21)*veil;
        vec2 lattice = vec2(atan(local.z,local.x),b);
        float gas = noise(lattice*vec2(5,10) - vec2(t,0));
        float star = hash(floor(lattice*vec2(98,37)));
        lit += ice * step(.995,star) * gas * shadow;
        if (b < 1.0) {
            lit = vec3(.006,.004,.019) + vec3(.047,.016,.072)*pow(b,10.0);
            stopAt = min(stopAt,front);
        }
        float edge = b-1.0;
        float glow = exp(-abs(edge)*8.0);
        float arc = .52+.25*sin(lattice.x*3.0-t*3.0)+.33*gas;
        float filament = exp(-abs(edge-.022)*96.0) + .34*exp(-abs(edge-.094)*70.0);
        if (pixel) {
            filament = abs(edge-.025)<.031 && arc>.42 ? 1.0 : 0.0;
            glow = floor(glow*4.0)*.25;
        }
        lit += (ember*glow*.82 + vec3(1.3,1.04,.72)*filament)*arc;
        color = mix(color,lit,visible);
    }
    if (b < 3.6 && size > .01) {
        float limit = stopAt / size;
        if (!pixel) {
            disk(color,ray,q/size,b,limit,basis,-1.0,.43);
            disk(color,ray,q/size,b,limit,basis,1.0,.52);
        }
        disk(color,ray,q/size,b,limit,basis,0.0,1.0);
    }
    // The tide lights nearby surfaces, never the silhouette of an object
    // already swallowed by the opaque horizon. Fade if the eye enters it.
    if (b > 1.0 && stopAt > 0.0)
        color += ember*.15*Phase.x*(1.0-smoothstep(2.0,6.5,length(surface-Center)));
    float inside = smoothstep(.35,1.08,length(Center)/size);
    fragColor = vec4(mix(texture(Scene,uv).rgb,color,inside),1.0);
}
