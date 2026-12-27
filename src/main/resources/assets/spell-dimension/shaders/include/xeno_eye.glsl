// Curved iris surface in a local orbital frame.
vec3 iris(vec3 color, vec2 q) {
    float z = q.y - .12*sin(q.x);
    float lid = abs(z) - 1.84*(1.-pow(abs(q.x)/3.92,1.55));
    float mask = 1.-smoothstep(-.17,.13,lid);
    float r = length(q);
    float a = atan(q.y,q.x)+r*2.13-time*1.8+.67*fbm(q*1.7-time*.32);
    vec2 curl = vec2(cos(a),sin(a));
    float smoke = fbm(curl*(2.3+r)+vec2(r*2.,time*.8));
    float fibers = noise(curl*14.+r*4.7);
    float spiral = pow(smoke*.74+fibers*.26,3.)*(.6+.4*sin(a*3.+r*4.));
    vec3 shade = ink + purple*spiral*3.6 + vec3(.16,.04,.37)*fall(r*1.2);
    float beat = .5+.5*cos(3.9*time-2.8*r);
    float corona = fall((r-.98-.13*beat+.26*Phase.z)*16.);
    float radial = noise(normalize(q+vec2(.0001))*38.+smoke*2.8);
    shade += vec3(.48,.11,.84)*corona*(.25+radial)*(.51+.59*beat);
    shade *= .73+.27*smoothstep(.39,1.4,r);
    float slit = length(q*vec2(3.85+.7*beat+Phase.z*6.,.86));
    float gleam = max(0.,1.-slit*.95);
    shade += (purple*.7 + frost*.35)*fall(slit*1.28)*(1.7+Phase.z);
    shade += frost*smoothstep(.04,.32,gleam)*1.47;
    shade += purple * fall((r-1.37+Phase.z*.55)*12.) * (smoke+.24)*.75;
    color = mix(color,shade,mask);
    color += purple*fall(lid*6.)*(.38+smoke)*(1.-smoothstep(3.6,4.3,abs(q.x)));
    color += (purple+frost*.36)*fall(1.85*r)*(.31+Phase.z);
    return color;
}

// Lids are fixed to the orbit, so the globe can turn beneath them.
// The upper fold crosses most of the cornea before meeting the lower.
vec3 eyelids(vec3 face, vec2 q, float opening) {
    float arch = sqrt(max(0.,1.-q.x*q.x));
    float seam = -.137 + .09*q.x + .034*sin(q.x*5.);
    float top = seam + 1.01*arch*opening;
    float low = seam - .65*arch*opening*opening;
    float edge = min(top-q.y,q.y-low);
    float aperture = smoothstep(-.009,.024,edge)*smoothstep(.0,.036,opening);
    float fold = exp(-abs(edge+.063)*29.);
    float arc = fbm(vec2(q.x*6.,q.y*4.-time*.22));
    vec3 lid = ink + purple*(.032*arc+.13*fold*(.26+arc));
    float contact = smoothstep(.0,.16,edge);
    return mix(lid,face*(.32+.68*contact),aperture);
}
