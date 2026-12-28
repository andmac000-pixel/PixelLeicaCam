package com.pixel.leicacam

object LeicaShader {
    const val VERTEX_SHADER = """#version 300 es
        in vec4 aPosition;
        in vec2 aTexCoord;
        out vec2 vTexCoord;
        void main() {
            gl_Position = aPosition;
            vTexCoord = aTexCoord;
        }
    """

    const val FRAGMENT_SHADER = """#version 300 es
        #extension GL_OES_EGL_image_external_essl3 : require
        precision mediump float;

        in vec2 vTexCoord;
        out vec4 fragColor;

        uniform samplerExternalOES uCameraTex;
        uniform int uLookMode;
        uniform float uTime;

        float grain(vec2 uv, float t) {
            return fract(sin(dot(uv + t, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
        }

        vec3 sCurve(vec3 c, float strength) {
            return mix(c, c * c * (3.0 - 2.0 * c), strength);
        }

        void main() {
            vec3 color = texture(uCameraTex, vTexCoord).rgb;

            if (uLookMode == 0) {
                color = sCurve(color, 0.55);
                float luma = dot(color, vec3(0.299, 0.587, 0.114));
                color += mix(vec3(-0.015, 0.005, 0.012), vec3(0.01, 0.0, -0.01), luma);
                color = mix(vec3(luma), color, 0.92);
            } else if (uLookMode == 1) {
                color = sCurve(color, 0.30);
                float luma = dot(color, vec3(0.299, 0.587, 0.114));
                color = mix(vec3(luma), color, 1.22);
            } else if (uLookMode == 2) {
                float mono = dot(color, vec3(0.35, 0.50, 0.15));
                mono = clamp((mono - 0.5) * 1.38 + 0.5, 0.0, 1.0);
                color = vec3(mono);
            } else {
                color = sCurve(color, 0.40);
                color = color * vec3(1.04, 1.01, 0.94) + vec3(0.02, 0.015, 0.01);
            }

            vec2 centered = vTexCoord - 0.5;
            float dist = length(centered);
            float vignette = smoothstep(0.85, 0.32, dist);
            float vigStrength = (uLookMode == 0 || uLookMode == 2) ? 0.30 : 0.18;
            color *= mix(1.0 - vigStrength, 1.0, vignette);

            float lumaFinal = dot(color, vec3(0.299, 0.587, 0.114));
            float grainWeight = 1.0 - abs(lumaFinal - 0.5) * 1.8;
            float grainAmp = (uLookMode == 2 || uLookMode == 3) ? 0.045 : 0.018;
            color += grain(vTexCoord * 800.0, uTime) * grainAmp * max(0.0, grainWeight);

            fragColor = vec4(clamp(color, 0.0, 1.0), 1.0);
        }
    """
}
