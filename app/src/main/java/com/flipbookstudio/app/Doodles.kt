package com.flipbookstudio.app

import java.text.Normalizer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

/** How a doodle moves after it has been drawn. */
enum class Motion { NONE, BOB, BOUNCE, SPIN, PULSE, SWAY, SHAKE, RISE, DRIVE }

/** One pen line, in a 0..1 box (y grows downwards). A closed stroke can be filled with a colour. */
class Stroke(val pts: FloatArray, val closed: Boolean, val fill: Int? = null, val width: Float = 1f)

/** Text drawn inside a doodle (for symbols such as ₹). */
class Label(val text: String, val x: Float, val y: Float, val size: Float)

class Doodle(
    val name: String,
    val strokes: List<Stroke>,
    val labels: List<Label>,
    val motion: Motion,
    val english: List<String>,
    val hindi: List<String>,
    /** Generic doodles only win when no specific doodle matches. */
    val generic: Boolean = false,
)

private const val YELLOW = 0xFFFFD54F.toInt()
private const val RED = 0xFFEF5350.toInt()
private const val GREEN = 0xFF81C784.toInt()
private const val DARK_GREEN = 0xFF66BB6A.toInt()
private const val BLUE = 0xFF64B5F6.toInt()
private const val SKY = 0xFFB3E5FC.toInt()
private const val ORANGE = 0xFFFFA726.toInt()
private const val PEACH = 0xFFFFCCBC.toInt()
private const val BROWN = 0xFFA1887F.toInt()
private const val PINK = 0xFFF48FB1.toInt()
private const val PURPLE = 0xFFBA68C8.toInt()
private const val GREY = 0xFFB0BEC5.toInt()
private const val SLATE = 0xFF78909C.toInt()
private const val WHITE = 0xFFFFFFFF.toInt()
private const val PALE = 0xFFFFF59D.toInt()
private const val INK = 0xFF1F1D2B.toInt()

/** Small builder that turns shapes into evenly spaced points, so the hand-drawn wobble looks even. */
private class Sketch {
    val strokes = mutableListOf<Stroke>()
    val labels = mutableListOf<Label>()
    private val step = 0.022f

    fun ellipse(cx: Float, cy: Float, rx: Float, ry: Float, fill: Int? = null, w: Float = 1f) {
        val n = max(16, (2 * PI * max(rx, ry) / step).toInt())
        val p = FloatArray(n * 2)
        for (i in 0 until n) {
            val a = 2 * PI * i / n
            p[i * 2] = cx + rx * cos(a).toFloat(); p[i * 2 + 1] = cy + ry * sin(a).toFloat()
        }
        strokes += Stroke(p, true, fill, w)
    }

    fun circle(cx: Float, cy: Float, r: Float, fill: Int? = null, w: Float = 1f) = ellipse(cx, cy, r, r, fill, w)

    /** Arc in degrees; 0° points right, 90° points down. */
    fun arc(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float, w: Float = 1f) {
        strokes += Stroke(arcPts(cx, cy, rx, ry, startDeg, sweepDeg), false, null, w)
    }

    fun arcPts(cx: Float, cy: Float, rx: Float, ry: Float, startDeg: Float, sweepDeg: Float): FloatArray {
        val len = Math.toRadians(kotlin.math.abs(sweepDeg).toDouble()) * max(rx, ry)
        val n = max(4, (len / step).toInt())
        return FloatArray((n + 1) * 2) { k ->
            val i = k / 2
            val a = Math.toRadians((startDeg + sweepDeg * i / n).toDouble())
            if (k % 2 == 0) cx + rx * cos(a).toFloat() else cy + ry * sin(a).toFloat()
        }
    }

    fun line(x1: Float, y1: Float, x2: Float, y2: Float, w: Float = 1f) = poly(false, null, w, x1, y1, x2, y2)

    fun rect(l: Float, t: Float, r: Float, b: Float, fill: Int? = null, w: Float = 1f) =
        poly(true, fill, w, l, t, r, t, r, b, l, b)

    fun poly(closed: Boolean, fill: Int?, w: Float, vararg c: Float) {
        strokes += Stroke(resample(c, closed), closed, fill, w)
    }

    fun shape(closed: Boolean, fill: Int?, w: Float, pts: FloatArray) {
        strokes += Stroke(resample(pts, closed), closed, fill, w)
    }

    fun label(text: String, x: Float, y: Float, size: Float) { labels += Label(text, x, y, size) }

    private fun resample(c: FloatArray, closed: Boolean): FloatArray {
        val out = ArrayList<Float>()
        val n = c.size / 2
        val segs = if (closed) n else n - 1
        for (s in 0 until segs) {
            val x1 = c[s * 2]; val y1 = c[s * 2 + 1]
            val x2 = c[((s + 1) % n) * 2]; val y2 = c[((s + 1) % n) * 2 + 1]
            val k = max(1, (hypot(x2 - x1, y2 - y1) / step).toInt())
            for (i in 0 until k) {
                out += x1 + (x2 - x1) * i / k; out += y1 + (y2 - y1) * i / k
            }
        }
        if (!closed) { out += c[c.size - 2]; out += c[c.size - 1] }
        return out.toFloatArray()
    }
}

private fun doodle(
    name: String, motion: Motion, en: String, hi: String, generic: Boolean = false, draw: Sketch.() -> Unit,
): Doodle {
    val s = Sketch().apply(draw)
    return Doodle(name, s.strokes, s.labels, motion, en.split(',').map { it.trim() }.filter { it.isNotEmpty() },
        hi.split(',').map { it.trim() }.filter { it.isNotEmpty() }, generic)
}

object Doodles {
    val all: List<Doodle> = listOf(
        doodle("sun", Motion.SPIN, "sun,sunny,sunshine,summer,bright,sunrise",
            "सूरज,सूर्य,धूप,गर्मी") {
            circle(.5f, .5f, .2f, YELLOW)
            for (i in 0 until 10) {
                val a = 2 * PI * i / 10
                line(.5f + .27f * cos(a).toFloat(), .5f + .27f * sin(a).toFloat(),
                    .5f + .4f * cos(a).toFloat(), .5f + .4f * sin(a).toFloat(), 1.2f)
            }
        },
        doodle("moon", Motion.BOB, "moon,night,sleep,dream,dreams,dark,evening,tonight",
            "चाँद,चांद,रात,नींद,सपना,सपने,शाम,अंधेरा") {
            val outer = arcPts(.5f, .5f, .3f, .3f, 60f, 240f)
            val inner = arcPts(.78f, .5f, .29f, .29f, 243.4f, -126.8f)
            shape(true, PALE, 1f, outer + inner)
            poly(true, YELLOW, .8f, .8f, .18f, .82f, .24f, .88f, .25f, .83f, .29f, .85f, .35f, .8f, .31f, .75f, .35f, .77f, .29f, .72f, .25f, .78f, .24f)
            circle(.82f, .7f, .02f, YELLOW)
        },
        doodle("star", Motion.PULSE, "star,stars,best,amazing,special,shine,wow,famous,awesome,great,magic",
            "तारा,तारे,सितारा,शानदार,बढ़िया,खास,कमाल,जादू") {
            val pts = FloatArray(20)
            for (i in 0 until 10) {
                val a = -PI / 2 + PI * i / 5
                val r = if (i % 2 == 0) .4f else .17f
                pts[i * 2] = .5f + r * cos(a).toFloat(); pts[i * 2 + 1] = .53f + r * sin(a).toFloat()
            }
            shape(true, YELLOW, 1.1f, pts)
        },
        doodle("heart", Motion.PULSE, "love,heart,care,like,kind,lovely,loves,loved",
            "प्यार,दिल,प्रेम,पसंद,मोहब्बत,प्यारा") {
            val n = 60
            val pts = FloatArray(n * 2)
            for (i in 0 until n) {
                val t = 2 * PI * i / n
                pts[i * 2] = .5f + .022f * (16 * sin(t).pow(3)).toFloat()
                pts[i * 2 + 1] = .47f - .022f * (13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t)).toFloat()
            }
            shape(true, RED, 1.1f, pts)
        },
        doodle("house", Motion.NONE, "home,house,family,room,stay,live",
            "घर,मकान,परिवार,कमरा,रहना") {
            rect(.22f, .5f, .78f, .85f, PEACH)
            poly(true, RED, 1f, .15f, .53f, .5f, .2f, .85f, .53f)
            rect(.44f, .64f, .56f, .85f, BROWN)
            rect(.27f, .58f, .38f, .69f, SKY)
            rect(.62f, .58f, .73f, .69f, SKY)
            line(.1f, .86f, .9f, .86f)
        },
        doodle("tree", Motion.SWAY, "tree,trees,forest,nature,plant,plants,park,garden,green,environment",
            "पेड़,पेड,जंगल,प्रकृति,पौधा,पौधे,बगीचा,हरा,पर्यावरण") {
            poly(true, BROWN, 1f, .45f, .55f, .55f, .55f, .57f, .88f, .43f, .88f)
            circle(.36f, .45f, .14f, GREEN)
            circle(.64f, .45f, .14f, GREEN)
            circle(.5f, .33f, .18f, DARK_GREEN)
            line(.18f, .88f, .82f, .88f)
        },
        doodle("cloud", Motion.BOB, "cloud,clouds,rain,raining,weather,storm,wind,monsoon,cold",
            "बादल,बारिश,मौसम,बरसात,हवा,तूफान,ठंड") {
            ellipse(.5f, .42f, .3f, .12f, WHITE)
            circle(.38f, .36f, .11f, WHITE)
            circle(.57f, .31f, .14f, WHITE)
            for ((x, y) in listOf(.35f to .62f, .5f to .62f, .65f to .62f, .42f to .78f, .58f to .78f))
                line(x, y, x - .03f, y + .1f, 1.1f)
        },
        doodle("flower", Motion.SWAY, "flower,flowers,spring,beautiful,rose,bloom,pretty",
            "फूल,सुंदर,सुन्दर,गुलाब,बसंत,खिल") {
            line(.5f, .52f, .5f, .92f, 1.1f)
            poly(true, GREEN, 1f, .5f, .75f, .62f, .66f, .7f, .7f, .6f, .78f)
            for (i in 0 until 6) {
                val a = 2 * PI * i / 6
                circle(.5f + .14f * cos(a).toFloat(), .37f + .14f * sin(a).toFloat(), .09f, PINK)
            }
            circle(.5f, .37f, .08f, YELLOW)
        },
        doodle("ball", Motion.BOUNCE, "ball,play,playing,game,games,sport,sports,cricket,football,fun,bounce,jump",
            "गेंद,खेल,खेलना,खेलते,क्रिकेट,मज़ा,मजा,मज़ेदार,मजेदार,कूद") {
            circle(.5f, .5f, .25f, RED)
            ellipse(.5f, .5f, .25f, .08f)
            ellipse(.5f, .5f, .08f, .25f)
        },
        doodle("car", Motion.DRIVE, "car,drive,travel,road,trip,bus,journey,ride,traffic",
            "गाड़ी,गाडी,कार,सफ़र,सफर,यात्रा,सड़क,सडक,बस") {
            poly(true, BLUE, 1f, .12f, .62f, .12f, .5f, .3f, .48f, .4f, .34f, .66f, .34f, .76f, .48f, .88f, .5f, .88f, .62f)
            poly(true, SKY, .8f, .42f, .38f, .52f, .38f, .52f, .48f, .34f, .48f)
            poly(true, SKY, .8f, .56f, .38f, .65f, .38f, .72f, .48f, .56f, .48f)
            circle(.3f, .64f, .08f, SLATE)
            circle(.7f, .64f, .08f, SLATE)
            line(.05f, .74f, .95f, .74f)
        },
        doodle("phone", Motion.SHAKE, "phone,call,mobile,app,message,online,internet,video,videos,social,instagram,youtube,reel,reels,channel",
            "फोन,फ़ोन,मोबाइल,कॉल,मैसेज,ऑनलाइन,इंटरनेट,वीडियो,चैनल,रील") {
            rect(.32f, .14f, .68f, .86f, SLATE)
            rect(.36f, .22f, .64f, .74f, SKY)
            circle(.5f, .8f, .025f)
            poly(true, RED, 1f, .46f, .4f, .46f, .56f, .58f, .48f)
        },
        doodle("money", Motion.PULSE, "money,rich,cash,pay,price,buy,sell,business,earn,earning,salary,save,saving,rupee,rupees,dollar,dollars,income,cost,invest",
            "पैसा,पैसे,रुपये,रुपया,कमाई,कमा,कमाना,व्यापार,बिज़नेस,बिजनेस,खरीद,बेच,बचत,कीमत,निवेश,अमीर") {
            for (y in listOf(.78f, .7f, .62f)) ellipse(.36f, y, .2f, .06f, YELLOW)
            circle(.63f, .38f, .2f, YELLOW)
            circle(.63f, .38f, .15f)
            label("₹", .63f, .38f, .2f)
        },
        doodle("book", Motion.BOB, "book,books,read,reading,learn,learning,study,school,knowledge,story,lesson,education,exam,teacher,class",
            "किताब,पढ़,पढ,पढ़ाई,पढाई,सीख,स्कूल,कहानी,ज्ञान,परीक्षा,शिक्षा,टीचर,कक्षा") {
            poly(true, WHITE, 1f, .5f, .32f, .13f, .25f, .13f, .76f, .5f, .83f)
            poly(true, WHITE, 1f, .5f, .32f, .87f, .25f, .87f, .76f, .5f, .83f)
            for (i in 0 until 4) {
                val y = .38f + i * .1f
                line(.19f, y, .44f, y + .04f, .7f)
                line(.56f, y + .04f, .81f, y, .7f)
            }
        },
        doodle("bulb", Motion.PULSE, "idea,ideas,think,thinking,smart,tip,tips,trick,tricks,secret,solution,brain,mind,genius,creative",
            "विचार,सोच,सोचो,आइडिया,तरीका,राज़,राज,उपाय,दिमाग,टिप्स,होशियार") {
            circle(.5f, .4f, .2f, PALE)
            rect(.42f, .6f, .58f, .72f, GREY)
            line(.42f, .64f, .58f, .64f, .7f); line(.42f, .68f, .58f, .68f, .7f)
            poly(false, null, .7f, .45f, .5f, .48f, .42f, .52f, .5f, .55f, .42f)
            for (a in listOf(-160, -125, -90, -55, -20)) {
                val r = Math.toRadians(a.toDouble())
                line(.5f + .26f * cos(r).toFloat(), .4f + .26f * sin(r).toFloat(),
                    .5f + .34f * cos(r).toFloat(), .4f + .34f * sin(r).toFloat(), 1.1f)
            }
        },
        doodle("clock", Motion.SWAY, "time,clock,minute,minutes,hour,hours,late,today,tomorrow,yesterday,wait,daily,every,week,year,seconds",
            "समय,वक्त,वक़्त,घड़ी,घडी,मिनट,घंटे,घंटा,आज,कल,रोज़,रोज,हफ्ते,साल,इंतज़ार") {
            circle(.5f, .5f, .3f, WHITE)
            for (i in 0 until 12) {
                val a = 2 * PI * i / 12
                line(.5f + .24f * cos(a).toFloat(), .5f + .24f * sin(a).toFloat(),
                    .5f + .28f * cos(a).toFloat(), .5f + .28f * sin(a).toFloat(), .7f)
            }
            line(.5f, .5f, .5f, .3f, 1.2f)
            line(.5f, .5f, .64f, .57f, 1.2f)
            circle(.5f, .5f, .02f, INK)
        },
        doodle("rocket", Motion.RISE, "rocket,launch,start,begin,success,successful,fly,future,boost,mission,dream,goal",
            "रॉकेट,शुरू,शुरुआत,सफलता,सफल,उड़,उड,भविष्य,मिशन,सपना") {
            poly(true, ORANGE, 1f, .42f, .66f, .5f, .88f, .58f, .66f)
            poly(true, RED, 1f, .38f, .5f, .26f, .7f, .38f, .66f)
            poly(true, RED, 1f, .62f, .5f, .74f, .7f, .62f, .66f)
            poly(true, WHITE, 1f, .5f, .1f, .62f, .3f, .62f, .66f, .38f, .66f, .38f, .3f)
            circle(.5f, .36f, .06f, SKY)
        },
        doodle("chart", Motion.PULSE, "growth,grow,increase,more,profit,result,results,data,percent,number,improve,better,level,up,rise,progress",
            "बढ़,बढ,बढ़त,ज़्यादा,ज्यादा,मुनाफा,नतीजा,नतीजे,बेहतर,प्रगति,तरक्की,ऊपर") {
            line(.15f, .12f, .15f, .86f, 1.1f); line(.15f, .86f, .9f, .86f, 1.1f)
            rect(.24f, .66f, .34f, .86f, BLUE)
            rect(.42f, .52f, .52f, .86f, GREEN)
            rect(.6f, .36f, .7f, .86f, ORANGE)
            poly(false, null, 1.2f, .2f, .56f, .42f, .42f, .58f, .44f, .82f, .18f)
            poly(false, null, 1.2f, .7f, .18f, .82f, .18f, .82f, .3f)
        },
        doodle("globe", Motion.SWAY, "world,earth,country,india,global,planet,everywhere,city,international,people",
            "दुनिया,धरती,देश,भारत,शहर,विश्व,हिंदुस्तान") {
            circle(.5f, .5f, .3f, SKY)
            poly(true, GREEN, .8f, .36f, .32f, .5f, .28f, .53f, .42f, .42f, .5f, .32f, .44f)
            poly(true, GREEN, .8f, .55f, .56f, .7f, .52f, .72f, .66f, .58f, .74f)
            ellipse(.5f, .5f, .12f, .3f, null, .7f)
            ellipse(.5f, .5f, .3f, .08f, null, .7f)
        },
        doodle("apple", Motion.BOUNCE, "food,eat,eating,apple,fruit,fruits,healthy,health,hungry,lunch,dinner,breakfast,cook,cooking,diet",
            "खाना,खा,सेब,फल,सेहत,स्वस्थ,भूख,नाश्ता,डाइट,पका") {
            circle(.5f, .56f, .25f, RED)
            line(.5f, .32f, .53f, .2f, 1.2f)
            poly(true, GREEN, 1f, .53f, .24f, .66f, .17f, .62f, .28f)
        },
        doodle("cup", Motion.BOB, "tea,coffee,chai,drink,cup,relax,break,water,morning",
            "चाय,कॉफी,कॉफ़ी,पानी,पी,आराम") {
            poly(true, PEACH, 1f, .28f, .42f, .68f, .42f, .64f, .78f, .32f, .78f)
            arc(.69f, .58f, .09f, .1f, -90f, 180f, 1.1f)
            ellipse(.48f, .8f, .3f, .05f, WHITE)
            for (x in listOf(.38f, .48f, .58f)) {
                poly(false, null, .8f, x, .36f, x + .03f, .3f, x, .24f, x + .03f, .18f, x, .12f)
            }
        },
        doodle("music", Motion.SWAY, "music,song,songs,sing,dance,sound,listen,party,beat",
            "गाना,गाने,गीत,संगीत,नाच,डांस,सुन,सुनो,पार्टी") {
            poly(true, PURPLE, 1f, .42f, .3f, .74f, .22f, .74f, .3f, .42f, .38f)
            line(.42f, .3f, .42f, .7f, 1.1f); line(.74f, .22f, .74f, .62f, 1.1f)
            ellipse(.35f, .72f, .09f, .065f, PURPLE)
            ellipse(.67f, .64f, .09f, .065f, PURPLE)
        },
        doodle("camera", Motion.SHAKE, "photo,photos,camera,picture,pictures,selfie,watch,look,see,film,movie,shoot",
            "फोटो,फ़ोटो,तस्वीर,कैमरा,देख,देखो,देखें,देखेंगे,फिल्म,सेल्फी") {
            poly(true, GREY, 1f, .35f, .33f, .4f, .24f, .6f, .24f, .65f, .33f)
            rect(.15f, .32f, .85f, .76f, GREY)
            circle(.5f, .54f, .15f, SLATE)
            circle(.5f, .54f, .08f, SKY)
            rect(.72f, .37f, .8f, .42f, YELLOW)
        },
        doodle("mountain", Motion.NONE, "mountain,mountains,hill,climb,challenge,hard,top,peak,difficult,journey",
            "पहाड़,पहाड,पर्वत,चढ़,चढ,लक्ष्य,मुश्किल,चुनौती,कठिन") {
            poly(true, GREY, 1f, .06f, .82f, .38f, .3f, .6f, .64f, .72f, .46f, .94f, .82f)
            poly(true, WHITE, .8f, .31f, .41f, .38f, .3f, .45f, .41f, .41f, .45f, .38f, .41f, .35f, .45f)
            line(.38f, .3f, .38f, .14f)
            poly(true, RED, .8f, .38f, .14f, .49f, .17f, .38f, .21f)
        },
        doodle("fish", Motion.DRIVE, "fish,sea,ocean,river,swim,swimming,beach,lake",
            "मछली,समुद्र,समंदर,नदी,तैर,तैरना,झील") {
            poly(true, ORANGE, 1f, .68f, .5f, .86f, .38f, .86f, .62f)
            ellipse(.46f, .5f, .24f, .13f, ORANGE)
            circle(.32f, .47f, .02f, INK)
            poly(false, null, .9f, .08f, .8f, .2f, .75f, .32f, .8f, .44f, .75f, .56f, .8f, .68f, .75f, .8f, .8f, .92f, .75f)
        },
        doodle("bird", Motion.BOB, "bird,birds,fly,flying,free,freedom,sky,air",
            "चिड़िया,चिडिया,पक्षी,पंछी,आज़ाद,आजाद,आसमान,आज़ादी") {
            poly(false, null, 1.2f, .14f, .42f, .22f, .34f, .3f, .42f, .38f, .34f, .46f, .42f)
            poly(false, null, 1.2f, .5f, .26f, .58f, .18f, .66f, .26f, .74f, .18f, .82f, .26f)
            poly(false, null, 1.2f, .42f, .62f, .5f, .54f, .58f, .62f, .66f, .54f, .74f, .62f)
        },
        doodle("question", Motion.SHAKE, "question,questions,what,why,who,which,ask,doubt,confused,problem,how,really",
            "सवाल,प्रश्न,क्या,क्यों,कौन,कैसे,समस्या,परेशानी,दिक्कत") {
            circle(.5f, .48f, .38f, PALE)
            shape(false, null, 1.6f, arcPts(.5f, .34f, .14f, .13f, 180f, 270f) + floatArrayOf(.5f, .47f, .5f, .6f))
            circle(.5f, .73f, .03f, INK)
        },
        doodle("check", Motion.PULSE, "yes,done,right,correct,true,finish,finished,complete,ready,easy,perfect,sure,simple",
            "हाँ,हां,सही,पूरा,तैयार,आसान,बिल्कुल,बिलकुल,ठीक") {
            circle(.5f, .5f, .3f, GREEN)
            poly(false, null, 1.8f, .36f, .5f, .46f, .62f, .66f, .38f)
        },
        doodle("gift", Motion.BOUNCE, "gift,gifts,surprise,birthday,offer,free,festival,diwali,celebrate,celebration,holi",
            "तोहफा,तोहफ़ा,उपहार,सरप्राइज़,सरप्राइज,जन्मदिन,त्योहार,दिवाली,होली,जश्न,ऑफर") {
            rect(.25f, .46f, .75f, .85f, PINK)
            rect(.2f, .36f, .8f, .47f, PINK)
            line(.5f, .36f, .5f, .85f, 1.4f)
            ellipse(.42f, .3f, .08f, .05f, YELLOW)
            ellipse(.58f, .3f, .08f, .05f, YELLOW)
        },
        doodle("fire", Motion.SHAKE, "fire,energy,power,powerful,strong,passion,burn,trending,viral,hot",
            "आग,ताकत,ताक़त,ऊर्जा,शक्ति,मजबूत,मज़बूत,वायरल") {
            poly(true, ORANGE, 1f, .5f, .1f, .62f, .3f, .7f, .5f, .68f, .68f, .58f, .82f, .42f, .82f, .32f, .68f, .3f, .5f, .4f, .34f, .45f, .48f)
            poly(true, YELLOW, .8f, .5f, .45f, .58f, .6f, .56f, .74f, .44f, .74f, .42f, .6f)
        },
        doodle("trophy", Motion.PULSE, "win,winner,winning,trophy,champion,prize,first,victory,won,award",
            "जीत,जीतो,जीते,विजेता,इनाम,पहला,पुरस्कार,चैंपियन") {
            arc(.3f, .3f, .1f, .1f, 90f, 180f, 1.1f)
            arc(.7f, .3f, .1f, .1f, -90f, 180f, 1.1f)
            poly(true, YELLOW, 1f, .3f, .18f, .7f, .18f, .66f, .44f, .5f, .54f, .34f, .44f)
            line(.5f, .54f, .5f, .7f, 1.3f)
            rect(.36f, .7f, .64f, .8f, BROWN)
        },
        doodle("bell", Motion.SHAKE, "subscribe,bell,notification,notifications,remind,reminder,alert",
            "सब्सक्राइब,घंटी,नोटिफिकेशन,याद") {
            poly(true, YELLOW, 1f, .5f, .2f, .62f, .26f, .66f, .45f, .7f, .62f, .78f, .7f, .22f, .7f, .3f, .62f, .34f, .45f, .38f, .26f)
            circle(.5f, .76f, .05f, ORANGE)
            circle(.5f, .17f, .03f)
        },
        doodle("arrow", Motion.DRIVE, "next,then,now,step,steps,way,path,move,change,forward,follow,go,let",
            "अगला,अगले,फिर,अब,कदम,रास्ता,बदल,बदलाव,चलो,चलिए", generic = true) {
            poly(false, null, 1.6f, .14f, .66f, .3f, .5f, .5f, .42f, .7f, .42f, .8f, .44f)
            poly(false, null, 1.6f, .7f, .32f, .82f, .44f, .7f, .56f)
        },
        doodle("person", Motion.BOB, "i,me,my,you,your,he,she,we,us,man,woman,boy,girl,friend,friends,person,kid,kids,child,children,student,students,everyone,guys,mom,dad,brother,sister",
            "मैं,मेरा,मेरी,आप,तुम,हम,वह,लड़का,लड़की,लडका,लडकी,दोस्त,बच्चा,बच्चे,आदमी,औरत,छात्र,माँ,पापा,भाई,बहन", generic = true) {
            circle(.5f, .22f, .1f, PEACH)
            arc(.5f, .22f, .055f, .05f, 20f, 140f, .8f)
            line(.5f, .32f, .5f, .62f, 1.2f)
            line(.5f, .4f, .3f, .28f, 1.2f); line(.5f, .4f, .7f, .28f, 1.2f)
            line(.5f, .62f, .36f, .88f, 1.2f); line(.5f, .62f, .64f, .88f, 1.2f)
        },
        doodle("smile", Motion.BOB, "happy,smile,hello,hi,hey,welcome,thanks,thank,good,nice,joy,laugh,glad,enjoy",
            "नमस्ते,नमस्कार,खुश,ख़ुश,खुशी,ख़ुशी,धन्यवाद,शुक्रिया,स्वागत,अच्छा,अच्छी,मुस्कान,हँस,हंस", generic = true) {
            circle(.5f, .5f, .3f, YELLOW)
            circle(.4f, .42f, .03f, INK); circle(.6f, .42f, .03f, INK)
            arc(.5f, .52f, .17f, .14f, 20f, 140f, 1.2f)
        },
        doodle("sad", Motion.SWAY, "sad,cry,bad,sorry,angry,lost,lose,fail,failure,mistake,mistakes,worry,stress,tired,pain,never",
            "दुखी,दुख,दुःख,रो,बुरा,माफ़,माफ,गुस्सा,गलती,ग़लती,चिंता,थक,दर्द,हार") {
            circle(.5f, .5f, .3f, SKY)
            circle(.4f, .42f, .03f, INK); circle(.6f, .42f, .03f, INK)
            arc(.5f, .74f, .15f, .1f, 200f, 140f, 1.2f)
            ellipse(.38f, .52f, .02f, .035f, BLUE)
        },
        doodle("bubble", Motion.BOB, "say,tell,talk,speak,word,words,comment,comments,share,chat,message",
            "बोल,बोलो,कह,कहा,बात,बातें,बताओ,बताते,शेयर,कमेंट", generic = true) {
            poly(true, WHITE, 1f, .36f, .6f, .26f, .8f, .5f, .64f)
            ellipse(.5f, .42f, .36f, .24f, WHITE)
            circle(.38f, .42f, .035f, INK); circle(.5f, .42f, .035f, INK); circle(.62f, .42f, .035f, INK)
        },
    )

    private val byName = all.associateBy { it.name }
    private val fallbacks = listOf("smile", "bubble", "star", "bulb", "arrow", "heart")

    fun named(name: String) = byName.getValue(name)

    private fun normalize(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFC)

    private fun tokens(text: String): List<String> =
        normalize(text).split(Regex("[\\s\\p{Punct}।॥“”‘’…–—]+")).filter { it.isNotEmpty() }

    private fun matches(token: String, keyword: String): Boolean {
        val k = normalize(keyword)
        // Short words must match exactly ("i" must not match "idea"); longer ones also match endings ("dosto" → "doston").
        return if (k.length <= 3) token == k else token.startsWith(k)
    }

    /**
     * Words that only hint at a picture ("simple", "watch", "today", "आज"…). A real object
     * named anywhere in the sentence ("money", "ball", "कहानी") wins over these.
     */
    private val weak: Set<String> = setOf(
        "watch", "look", "see", "simple", "easy", "right", "sure", "ready", "yes", "done", "true", "correct",
        "today", "tomorrow", "yesterday", "every", "daily", "week", "year", "wait", "late", "time", "minute", "minutes",
        "more", "up", "better", "level", "number", "result", "results", "best", "great", "special", "amazing", "awesome",
        "wow", "start", "begin", "goal", "dream", "what", "why", "who", "which", "how", "really", "think", "know",
        "trick", "tricks", "tip", "tips", "like", "kind", "hot", "strong", "people", "everywhere", "video", "online", "first", "free", "fun", "play",
        "देख", "देखो", "देखें", "देखेंगे", "आज", "कल", "रोज़", "रोज", "समय", "सही", "ठीक", "आसान", "हाँ", "हां", "बिल्कुल",
        "क्या", "क्यों", "कौन", "कैसे", "ज़्यादा", "ज्यादा", "ऊपर", "बेहतर", "बढ़िया", "शानदार", "खास", "कमाल",
        "शुरू", "सोच", "पसंद", "पहला", "वीडियो", "मज़ा", "मजा", "मज़ेदार", "मजेदार",
    ).map { normalize(it) }.toSet()

    /** Doodles whose keywords appear in [text], best first: real objects, then hint words, then generic doodles. */
    fun ranked(text: String): List<Doodle> {
        val toks = tokens(text)
        val found = mutableListOf<Triple<Doodle, Int, Int>>()  // doodle, tier, position
        for (d in all) {
            var best: Pair<Int, Int>? = null
            for ((pos, t) in toks.withIndex()) {
                val kw = (d.english + d.hindi).firstOrNull { matches(t, it) } ?: continue
                val tier = when {
                    d.generic -> 2
                    normalize(kw) in weak -> 1
                    else -> 0
                }
                if (best == null || tier < best.first || (tier == best.first && pos < best.second)) best = tier to pos
            }
            if (best != null) found += Triple(d, best.first, best.second)
        }
        return found.sortedWith(compareBy({ it.second }, { it.third })).map { it.first }
    }

    /** Doodles named by a real object in [text] (not hint words, not generic doodles), first mention first. */
    fun strong(text: String): List<Doodle> {
        val toks = tokens(text)
        val found = mutableListOf<Pair<Doodle, Int>>()
        for (d in all) {
            if (d.generic) continue
            val pos = toks.indexOfFirst { t ->
                val kw = (d.english + d.hindi).firstOrNull { matches(t, it) }
                kw != null && normalize(kw) !in weak
            }
            if (pos >= 0) found += d to pos
        }
        return found.sortedBy { it.second }.map { it.first }
    }

    /** Picks one doodle per sentence, avoiding the same doodle twice in a row. */
    fun pickFor(sentences: List<String>): List<Doodle> {
        val out = mutableListOf<Doodle>()
        var fb = 0
        for (s in sentences) {
            val prev = out.lastOrNull()
            val choice = ranked(s).firstOrNull { it != prev }
                ?: generateSequence { named(fallbacks[fb++ % fallbacks.size]) }.first { it != prev }
            out += choice
        }
        return out
    }
}
