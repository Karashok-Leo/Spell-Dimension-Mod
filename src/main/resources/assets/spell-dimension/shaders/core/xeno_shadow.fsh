#version 150
uniform sampler2D Depth;
uniform sampler2D FarSide;
uniform mat4 InverseClip;
uniform float BackPass;
uniform vec3 Camera;
uniform vec3 Mouth;
uniform vec2 Clearance;
uniform vec4 XenoPlane; // arena-facing normal and offset in encounter space
uniform vec2 UpperArm; // elbow station and upper-arm length, both in bind space
uniform vec3 Thumb;
uniform vec3 Along;
uniform float Time;
uniform float Density;
in vec3 p;
in vec3 material;
in vec3 n;
out vec4 fragColor;

// Anisotropic folds in a continuous, wrist-relative field. The low-frequency
// flow bends a second, narrower current instead of scattering surface noise.
vec2 currents(vec3 q, float t) {
    vec3 a = q*vec3(.46,.129,.43);
    a.y -= t*.51;
    vec3 b = sin(a.yzx*1.16+cos(a.zxy*.87+vec3(t*.24,.7,-t*.17)));
    vec3 c = a + b*1.14 + .45*sin(a.zxy*1.8+b.yzx+t*.29);
    float band = sin(dot(c,vec3(.92,.67,.83))+.7*cos(c.z*1.8+c.x-t*.42));
    float inner = cos(c.x*2.54-c.z*1.81+.46*c.y+1.61*band+t*.35);
    float fold = sin(3.38*c.z+2.76*c.x+.69*c.y+.86*inner-t*.33);
    float eddy = sin(1.69*c.x-c.z+1.56*b.y+.47*a.y-.16*t);
    float sheet = .5+.34*band+.16*eddy;
    float filament = smoothstep(.03,1.,fold)*(.5+.5*inner);
    filament += .32*smoothstep(.58,1.,cos(dot(c,vec3(5.2,.76,-5.8))+eddy*1.73+.24*t))*sheet;
    return vec2(sheet,filament);
}

void main() {
    // Clip both depth passes. Hidden folds must not thicken the visible skin.
    float crossing = dot(XenoPlane,vec4(p,1.));
    float upper = (-material.y - UpperArm.x) / UpperArm.y;
    if (crossing <= 0. || upper >= .999) {
        discard;
    }
    // Guard both passes against triangles grazing the rim after vertex
    // displacement. Use the same local frame as the animated aperture.
    if (crossing < 2.) {
        vec3 right = normalize(vec3(XenoPlane.z,0.,-XenoPlane.x));
        vec3 up = cross(XenoPlane.xyz,right);
        vec2 section = vec2(dot(p-Mouth,right),dot(p-Mouth,up))/Clearance;
        if (dot(section,section)>.94*.94) {
            discard;
        }
    }
    if (BackPass > .5) {
        fragColor = vec4(0.);
        return;
    }
    ivec2 pixel = ivec2(gl_FragCoord.xy);
    float terrain = texelFetch(Depth,pixel,0).r;
    if (gl_FragCoord.z > terrain) {
        discard;
    }
    vec3 N = normalize(n);
    vec3 V = normalize(Camera-p);
    float facing = clamp(abs(dot(N,V)),0.,1.);
    // Integrate only to the closest solid obstacle. Internal
    // contours (e.g. curled fingers over the palm) retain the shadow behind
    // them instead of cutting bright slits all the way to the background.
    float chord = facing*4.;
    if (Density >= 1.) {
        float exitZ = min(terrain,1.-texelFetch(FarSide,pixel,0).r);
        vec2 uv = gl_FragCoord.xy/vec2(textureSize(Depth,0));
        vec4 farPoint = InverseClip*vec4(uv*2.-1.,exitZ*2.-1.,1.);
        chord = max(0.,length(farPoint.xyz/farPoint.w)-length(p-Camera));
    }
    mat3 basis = mat3(Thumb,Along,cross(Thumb,Along));
    vec3 q = vec3(-material.x,material.yz);
    vec2 flow = currents(q,Time);
    vec2 under = currents(q*.77-(V*basis)*min(2.2,.37*chord)+vec3(3.,.5,-1.),Time*.83);
    float mist = .57*flow.x+.43*under.x;
    float veil = flow.y*(.26+.74*flow.x)+under.y*.57;
    // Beer-Lambert absorption with low-frequency density variation.
    float path = min(4.4,chord) * (.4+.6*smoothstep(.02,.68,facing));
    path = mix(path,3.75,smoothstep(4.8,8.5,chord)*.75);
    float alpha = 1.-exp(-path*(1.05-.28*mist-.17*veil));
    float scatter = .5+.5*dot(N,vec3(-.49,.77,.4));
    vec3 color = vec3(.016,.006,.042);
    color += vec3(.148,.063,.306)*mist*mist*(.57+.85*scatter);
    color += vec3(.094,.056,.184)*under.x*(.25+.75*scatter);
    color += mix(vec3(.145,.044,.31),vec3(.214,.174,.43),under.x)*veil*(.52+.58*scatter);
    // Broken edge light travels down the forearm into the finger pads.
    float ridge = pow(1.-facing,2.4)*smoothstep(.19,.73,veil+.32*mist);
    float tide = .5+.5*cos(.56*material.y-4.6*Time+3.2*mist);
    color += vec3(.27,.13,.61)*ridge*(.32+1.3*tide);
    color += vec3(.14,.042,.28)*veil*veil*tide;
    // World distance reveals fingertips, wrist and elbow in crossing order.
    // Bind distance feathers the upper arm independently of pose and viewpoint.
    float lip = smoothstep(0.,1.6+.8*mist,crossing);
    float extend = smoothstep(3.,18.,crossing);
    lip *= 1.-smoothstep(.41+.23*extend+.08*mist,.98+.018*extend,upper);
    float reflection = exp(-.51*crossing)*(1.-facing)*(.32+.68*veil);
    color += vec3(.46,.25,.96)*reflection;
    // A camera inside the solid sees its exit surface, with no additional
    // chord behind it. Keep that space filled with diffuse interior haze.
    if (Density>=1.) {
        float inner = (1.-smoothstep(.01,.24,chord))*smoothstep(.05,.34,facing);
        float close = 1.-smoothstep(.08,1.84,length(Camera-p));
        float air = max(inner,close);
        color = mix(color,vec3(.036,.016,.084)+mist*vec3(.076,.029,.115),air);
        alpha = mix(alpha,.87,air);
    }
    alpha *= Density*lip;
    color = mix(vec3(.019,.005,.051),color,lip);
    if (alpha < .004) {
        discard;
    }
    fragColor = vec4(color*alpha*mix(.46,1.,Density),alpha);
}
