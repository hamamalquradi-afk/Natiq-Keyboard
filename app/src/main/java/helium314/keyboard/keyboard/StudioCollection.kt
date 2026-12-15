// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Path
import androidx.core.graphics.ColorUtils

/** Normalized vector plates, independent of key coordinates and screen density. */
internal object StudioCollection {
    val names = listOf("Gilded arch","Polar rings","Silk dunes","Night circuit","Petal fan",
        "Prism","Lunar orbit","Monsoon","Mashrabiya","Black vinyl")
    val arabic = listOf("قوس ذهبي","حلقات قطبية","كثبان الحرير","دارة ليلية","بتلات",
        "منشور","مدار القمر","المطر","مشربية","أسطوانة سوداء")
    private val backgrounds = intArrayOf(0x241907,0x041a30,0x331225,0x001d1d,0x230f32,
        0x100f31,0x0c1630,0x071f29,0x231708,0)
    private val inks = intArrayOf(0xf9ca63,0x86eaff,0xf8a4a0,0x5affcb,0xf397ff,
        0x99aaff,0xfcecca,0x6dbdfc,0xeebb77,0xaaaaaa)
    fun style(i:Int, ar:Boolean):StudioStyle {
        val ink = inks[i] or 0xff000000.toInt()
        val base = backgrounds[i] or 0xff000000.toInt()
        return StudioStyle(name=if(ar) arabic[i] else names[i],bg=base,
            key=ColorUtils.blendARGB(base,ink,.19f),function=ColorUtils.blendARGB(base,ink,.30f),
            tools=ink,accent=ColorUtils.blendARGB(base,ink,.42f),opacity=70,
            radius=listOf(5,24,12,2,18,0,22,9,4,14)[i],outline=if(i%3==0)1 else 0,
            motif=i+1, effect=when(i){1->1;3->2;6->3;else->0}, density=6)
    }

    fun plate(motif:Int) = Path().apply {
        when(motif) {
            1 -> for(i in 0..6) {
                val x=8f+i*5
                moveTo(x,104f); lineTo(x,55f)
                quadTo(x,15f,100f,i*4f); quadTo(200-x,15f,200-x,55f); lineTo(200-x,104f)
            }
            2 -> for(i in 1..16) addCircle(30f+i*9,12f+i*3,i*4f,Path.Direction.CW)
            3 -> for(i in 0..17) {
                moveTo(0f,26f+i*4); cubicTo(57f,-60f+i*9,121f,139f-i*4,200f,13f+i*5)
            }
            4 -> for(i in 0..11) {
                val y=5f+8*i
                moveTo(0f,y); lineTo(14f+i*8,y); rLineTo(14f,-14f); rLineTo(50f,0f)
                addCircle(78f+i*8,y-14,2f,Path.Direction.CW)
            }
            5 -> for(i in 0..23) {
                val a=i*Math.PI/12
                val x=70*kotlin.math.cos(a).toFloat()
                val y=70*kotlin.math.sin(a).toFloat()
                moveTo(150f,78f); quadTo(150+x/2-y/7,78+y/2+x/7,150+x,78+y)
                quadTo(150+x/2+y/7,78+y/2-x/7,150f,78f)
            }
            6 -> for(i in 0..10) { moveTo(20f*i,0f);lineTo(118f,70f);lineTo(200f-i*20,100f) }
            7 -> {
                addCircle(144f,38f,24f,Path.Direction.CW)
                for(i in 0..7) { moveTo(0f,80f+i*3);quadTo(144f,60f-i*4,205f,5f+i*4) }
                for(i in 0..38) addCircle((i*37%200).toFloat(),(i*i*3%97).toFloat(),.65f,Path.Direction.CW)
            }
            8 -> for(i in 0..85) {
                moveTo((i*43%225).toFloat(),(i*17%125-23).toFloat());rLineTo(-12f,23f)
            }
            9 -> for(i in 0..9) for(j in 0..4) {
                val x=i*22f; val y=j*22f
                addRect(x+3,y+3,x+19,y+19,Path.Direction.CW)
                moveTo(x+11,y);rLineTo(11f,11f);rLineTo(-11f,11f);rLineTo(-11f,-11f);close()
            }
            10 -> for(i in 1..35) addCircle(170f,76f,8f+i*2,Path.Direction.CW)
        }
    }
}
