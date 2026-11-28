package dev.f50.console

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView

@Composable
fun Modifier.glassOptics(
    dark: Boolean,
    card: Boolean,
    accented: Boolean = false,
    selected: Boolean = false,
    pressDepth: Float = 0f,
): Modifier? {
    if (Build.VERSION.SDK_INT < 33) return null
    val shader = remember { GlassShader.create() } ?: return null
    val brush = remember(shader) { ShaderBrush(shader) }
    val view = LocalView.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    val positioned = if (card) onGloballyPositioned { origin = it.positionInRoot() } else this
    return positioned.drawWithCache {
        onDrawBehind {
            val rootWidth = if (card) view.width.toFloat().coerceAtLeast(size.width) else size.width
            val rootHeight = if (card) view.height.toFloat().coerceAtLeast(size.height) else size.height
            GlassShader.configure(shader, rootWidth, rootHeight, origin, size.width, size.height, density,
                dark, card, accented, selected, pressDepth)
            drawRect(brush)
        }
    }
}

@RequiresApi(33)
private object GlassShader {
    fun create(): RuntimeShader? = runCatching { RuntimeShader(SOURCE) }.getOrNull()

    fun configure(shader: RuntimeShader, width: Float, height: Float, origin: Offset, cardWidth: Float,
        cardHeight: Float, density: Float, dark: Boolean, card: Boolean, accented: Boolean, selected: Boolean,
        pressDepth: Float) {
        shader.setFloatUniform("viewport", width.coerceAtLeast(1f), height.coerceAtLeast(1f))
        shader.setFloatUniform("origin", origin.x, origin.y)
        shader.setFloatUniform("bounds", cardWidth, cardHeight)
        shader.setFloatUniform("pixelsPerDp", density)
        shader.setFloatUniform("mode", if (dark) 1f else 0f, if (card) 1f else 0f,
            if (accented) 1f else 0f, if (selected) 1f else 0f)
        shader.setFloatUniform("lens", if (EXPERIMENTAL_GLASS) 1f else 0f, pressDepth.coerceIn(0f, 1f))
    }

    private const val SOURCE = """
        uniform float2 viewport;
        uniform float2 origin;
        uniform float2 bounds;
        uniform float pixelsPerDp;
        uniform float4 mode;
        uniform float2 lens;

        float glow(float2 uv, float2 center, float2 spread) {
            float2 v = (uv - center) / spread;
            return exp(-dot(v, v));
        }

        float3 scene(float2 pixel) {
            float2 uv = pixel / viewport;
            float3 light = mix(float3(.92,.95,.90), float3(.83,.90,.94), clamp(uv.y, 0.0, 1.0));
            light = mix(light, float3(.71,.82,.72), .55 * glow(uv, float2(.05,.15), float2(.72,.31)));
            light = mix(light, float3(.99,.98,.92), .76 * glow(uv, float2(.77,.49), float2(.54,.27)));
            light = mix(light, float3(.67,.84,.88), .40 * glow(uv, float2(.81,.88), float2(.55,.31)));
            float3 dark = mix(float3(.047,.090,.105), float3(.039,.066,.100), clamp(uv.y, 0.0, 1.0));
            dark += float3(.10,.15,.13) * glow(uv, float2(.00,.16), float2(.63,.32));
            dark += float3(.035,.074,.105) * glow(uv, float2(.92,.71), float2(.63,.33));
            float3 color = mix(light, dark, mode.x);
            float wave = uv.y - (.28 + .31 * uv.x + .14 * sin(4.1 * uv.x - .7));
            float second = uv.y - (.80 - .22 * uv.x + .055 * sin(5.1 * uv.x + .2));
            float ribbon = exp(-pow(abs(wave) / .105, 2.0));
            float line = exp(-pow(abs(wave + .045) / .014, 2.0));
            float thin = exp(-pow(abs(second) / .034, 2.0));
            color = mix(color, mix(float3(.53,.77,.78), float3(.12,.32,.38), mode.x), ribbon * .36);
            color = mix(color, mix(float3(.96,.99,.97), float3(.28,.49,.52), mode.x), line * .26);
            color = mix(color, mix(float3(.68,.77,.91), float3(.20,.29,.47), mode.x), thin * .25);
            return color;
        }

        float3 glassLens(float2 p, float2 normal, float distance, float unit) {
            float depth = lens.y;
            float bevel = 1.0 - smoothstep(.4, 12.0 + depth * 6.0, distance / unit);
            float2 point = origin + p - normal * bevel * (36.0 + 18.0 * depth) * unit;
            float3 face = scene(point);
            if (bevel > .001 || depth > .001) {
                float blur = (2.8 * bevel + 3.0 * depth) * unit;
                face = face * .44 + (scene(point + float2(blur,0)) + scene(point - float2(blur,0))
                    + scene(point + float2(0,blur)) + scene(point - float2(0,blur))) * .14;
            }
            if (bevel > .001) {
                float spread = bevel * (3.0 + depth * 2.0) * unit;
                face.r = mix(face.r, scene(point - normal * spread).r, bevel * .45);
                face.b = mix(face.b, scene(point + normal * spread).b, bevel * .62);
            }

            float3 tint = mix(float3(.97,1.0,.98), float3(.096,.148,.175), mode.x);
            float3 accent = mix(float3(.81,.92,.85), float3(.125,.246,.219), mode.x);
            face = mix(face, mix(tint, accent, mode.z), .06 + .10 * mode.x + .065 * mode.z);
            float ridge = exp(-pow((distance / unit - .77) / .65, 2.0));
            float inner = exp(-pow((distance / unit - 3.2) / 1.55, 2.0));
            float upper = max(0.0, dot(normal, normalize(float2(-.48,-1.0))));
            float lower = max(0.0, dot(normal, normalize(float2(.40,1.0))));
            float3 highlight = mix(float3(1.0,.999,.98), float3(.72,.89,.92), mode.x);
            float3 fringe = mix(float3(.59,.82,.89), float3(.25,.58,.72), mode.x);
            face = mix(face, highlight, ridge * (.12 + .47 * upper + .11 * lower));
            face = mix(face, fringe, inner * (.08 + .19 * lower + .18 * depth));
            return mix(face, mix(float3(.51,.71,.56), float3(.73,.87,.60), mode.x), mode.w * ridge * .62);
        }

        half4 main(float2 p) {
            if (mode.y < .5) return half4(half3(scene(p)), 1.0);
            float unit = pixelsPerDp;
            float2 center = bounds * .5;
            float2 local = p - center;
            float radius = min(24.0 * unit, min(center.x, center.y));
            float2 q = abs(local) - center + radius;
            float2 bevel = max(q, 0.0);
            float distance = radius - length(bevel) - min(max(q.x,q.y), 0.0);
            float2 normal = bevel / max(length(bevel), .001) * sign(local);
            if (lens.x > .5) {
                if (max(q.x,q.y) <= 0.0) {
                    normal = q.x > q.y ? float2(sign(local.x),0) : float2(0,sign(local.y));
                }
                return half4(half3(glassLens(p, normal, distance, unit)), 1.0);
            }
            float edge = 1.0 - smoothstep(.5 * unit, 9.0 * unit, distance);
            float2 refracted = origin + p - normal * edge * 29.0 * unit;
            float3 face = scene(refracted);
            float3 clearTint = mix(float3(.995,.999,.985), float3(.118,.177,.205), mode.x);
            float3 statusTint = mix(float3(.86,.95,.80), float3(.149,.265,.232), mode.x);
            face = mix(face, mix(clearTint, statusTint, mode.z), .070 + .11 * mode.x + .047 * mode.z);
            float3 rimSample = scene(refracted + normal * 3.5 * unit);
            face = mix(face, float3(face.r, mix(face.g, rimSample.g, .45), rimSample.b), edge * .32);

            float topLight = max(0.0, dot(normal, normalize(float2(-.48,-1.0))));
            float bottomLight = max(0.0, dot(normal, normalize(float2(.28,1.0))));
            float narrow = 1.0 - smoothstep(.28 * unit, 1.30 * unit, distance);
            float inner = smoothstep(1.35 * unit, 2.05 * unit, distance)
                * (1.0 - smoothstep(2.15 * unit, 3.0 * unit, distance));
            float3 reflection = mix(float3(1.0,.998,.96), float3(.67,.86,.91), mode.x);
            face = mix(face, reflection, (.08 + topLight * .57) * narrow + topLight * inner * .075);
            float sideLight = max(0.0, dot(normal, normalize(float2(1.0,.38))));
            face = mix(face, mix(float3(.79,.94,.96), float3(.34,.68,.80), mode.x),
                sideLight * inner * mix(.16,.25,mode.x));
            face = mix(face, mix(float3(.32,.53,.54), float3(.25,.42,.48), mode.x),
                bottomLight * narrow * .11);
            face = mix(face, mix(float3(.56,.72,.51), float3(.73,.87,.60), mode.x), mode.w * narrow * .62);
            return half4(half3(face), 1.0);
        }
    """
}
