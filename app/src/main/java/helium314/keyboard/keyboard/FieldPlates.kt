// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.keyboard

import android.graphics.Path
import androidx.core.graphics.ColorUtils
import kotlin.math.*

/** Original 200 × 100 vector illustrations. Geometry is built once per drawable. */
internal object FieldPlates {
    val en = listOf("Summit","Red Sea","Acacia","Milky Way","Sound desk","Coral","Terraces","City after dark",
        "Aden harbour","Moon gate","Kufic weave","Wind tunnel","Cedar grove","Aurora","Obsidian facets","Blue mesh")
    val ar = listOf("القمم","البحر الأحمر","السمر","درب التبانة","استوديو الصوت","المرجان","المدرجات","أضواء المدينة",
        "ميناء عدن","بوابة القمر","نسيج كوفي","نفق الرياح","غابة الأرز","الشفق","حجر السبج","الشبكة الزرقاء")
    private val palette = listOf(0x122833,0x002433,0x291b0f,0x160d30,0x050611,0x30131c,0x112416,0x181124,
        0x281526,0x071929,0x101d26,0x14131c,0x092425,0x001726,0,0x041537)
    private val ink = listOf(0xc0e4ff,0x54e0e9,0xffcf8a,0xf8baff,0x76ff86,0xffaba4,0xa8eb8c,0xffbc65,
        0xffbca1,0xbceaff,0xf7d277,0xe4cfff,0x94edd4,0x65ffd9,0xcccccc,0x99bfff)
    fun style(i:Int,arabic:Boolean): StudioStyle {
        val bg = palette[i] or -0x1000000
        val fg = ink[i] or -0x1000000
        fun blend(t:Float)=ColorUtils.blendARGB(bg,fg,t)
        return StudioStyle(name=(if(arabic)ar else en)[i],bg=bg,key=blend(.14f),function=blend(.23f),
            tools=fg,accent=blend(.36f),opacity=82,radius=listOf(2,11,18,6,0,24,8,4)[i%8],
            outline=if(i in listOf(4,10,14,15)) 1 else 0,motif=101+i,
            effect=when(i){1->2;3->3;7->1;13->4;else->0},speed=25,density=5).checked()
    }
    fun draw(id:Int)=Path().apply {
        fun circle(x:Float,y:Float,r:Float)=addCircle(x,y,r,Path.Direction.CW)
        when(id) {
            101 -> for (j in 0..4) {
                moveTo(-5f,64f+j*9)
                for(i in 1..14) lineTo(i*15f,40f+j*10+(i*17+j*23)%37-(if(i in 7..9) 24f else 0f))
            }
            102 -> for(j in 0..10) {
                moveTo(-18f,j*10f)
                repeat(6) { rCubicTo(15f,-14f,21f,14f,40f,0f) }
            }
            103 -> {
                circle(146f,34f,23f)
                for(i in 0..18) {
                    moveTo(76f,105f)
                    quadTo(72f,58f,18f+6*i,30f+abs(i-9)*2)
                    circle(18f+6*i,30f+abs(i-9)*2,6f+i%4)
                }
            }
            104 -> for(i in 1..340) {
                val angle=i*.082+i%3*2*PI/3
                circle(100f+cos(angle).toFloat()*i*.32f,50f+sin(angle).toFloat()*i*.15f,.3f+i%5*.21f)
            }
            105 -> for(i in 0..39) {
                val h=4f+(i*i*17)%42
                addRect(i*5f,50-h,i*5f+3,50+h,Path.Direction.CW)
            }
            106 -> for(i in 0..65) circle((i*67%201).toFloat(),(i*i*13%103).toFloat(),2f+i%11)
            107 -> for(i in 0..16) {
                moveTo(-4f,110f-i*4)
                cubicTo(40f,70f-i*6,110f,130f-i*8,205f,48f-i*4)
            }
            108 -> for(i in 0..19) {
                val y=10f+(i*37)%60
                addRect(10f*i,y,10f*i+9,102f,Path.Direction.CW)
                for(j in 1..5) { moveTo(10f*i+2,y+4*j);rLineTo(5f,0f) }
            }
            109 -> {
                circle(45f,30f,19f)
                for(i in 0..2) {
                    val x=82f+i*42
                    moveTo(x,70f);rLineTo(0f,-48f+i*8);rLineTo(20f,46f-i*8);close()
                    moveTo(x-9,73f);rLineTo(38f,0f);rLineTo(-9f,7f);rLineTo(-22f,0f);close()
                }
                for(i in 0..5) { moveTo(0f,84f+i*3);rLineTo(200f,0f) }
            }
            110 -> for(i in 0..8) {
                val x=18f+i*8
                moveTo(x,100f);lineTo(x,58f);quadTo(x,25f,100f,3f+i*5)
                quadTo(200-x,25f,200-x,58f);lineTo(200-x,100f)
            }
            111 -> for(i in 0..7) for(j in 0..3) {
                moveTo(i*26f,j*26f)
                for(n in 6 downTo 1) { val d=n*4f*(if(n%2==0)1 else -1);rLineTo(d,0f);rLineTo(0f,d) }
            }
            112 -> for(i in 0..24) { moveTo(i*9f,0f);cubicTo(205f,22f,-10f,75f,200f-i*9,100f) }
            113 -> for(i in 0..13) for(j in 0..3) {
                moveTo(15f*i,10f+(i*17)%42+9*j);rLineTo(-12f,26f);rLineTo(24f,0f);close()
            }
            114 -> for(i in 0..38) { moveTo(0f,32f+i);cubicTo(30f,-64f+i*2,105f,145f-i,211f,14f+i) }
            115 -> for(i in 0..7) for(j in 0..3) {
                moveTo(i*28f,j*28f);rLineTo(28f,0f);rLineTo(-10f-i%3*4,28f);close()
            }
            116 -> for(i in 0..10) for(j in 0..6) {
                val x=i*20f+(j%2)*10
                val y=j*16f
                circle(x,y,2f);moveTo(x-10,y-16);lineTo(x,y);lineTo(x+10,y-16)
            }
        }
    }
}
