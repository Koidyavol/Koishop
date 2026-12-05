package com.koishop.supermarket

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import java.util.Locale
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

private enum class GameMode { MOVE, BUILD, STOCK, STAFF }

private enum class BuildingType(
    val title: String, val shortName: String, val cost: Int,
    val baseWidth: Int, val baseHeight: Int, val color: Int, val detailColor: Int
) {
    ENTRANCE("Pintu masuk", "PINTU", 0, 1, 1, Color.rgb(75, 155, 112), Color.rgb(226, 245, 218)),
    SHELF("Rak barang", "RAK", 850, 1, 1, Color.rgb(210, 151, 77), Color.rgb(255, 224, 157)),
    FRIDGE("Kulkas", "DINGIN", 1_250, 1, 2, Color.rgb(92, 155, 190), Color.rgb(207, 237, 246)),
    CHECKOUT("Kasir", "KASIR", 1_100, 2, 1, Color.rgb(205, 113, 91), Color.rgb(255, 220, 192)),
    BAKERY("Toko roti", "ROTI", 1_800, 2, 1, Color.rgb(202, 151, 71), Color.rgb(255, 231, 175)),
    STORAGE("Gudang", "GUDANG", 2_500, 2, 2, Color.rgb(119, 132, 125), Color.rgb(221, 226, 215)),
    DECOR("Tanaman", "HIASAN", 450, 1, 1, Color.rgb(93, 151, 96), Color.rgb(203, 230, 184))
}

private data class Building(
    val id: Int, val type: BuildingType, var x: Int, var y: Int, var rotation: Int = 0
) {
    val width: Int get() = if (rotation % 2 == 0) type.baseWidth else type.baseHeight
    val height: Int get() = if (rotation % 2 == 0) type.baseHeight else type.baseWidth
}

private data class BoardLayout(val left: Float, val top: Float, val cell: Float, val size: Float)

private data class BuyerStyle(
    val skin: Int,
    val hair: Int,
    val shirt: Int,
    val pants: Int,
    val bagColor: Int,
    val hairStyle: Int,
    val accessory: Int
)


class SupermarketGameView(context: Context) : View(context) {
    private val prefs = context.getSharedPreferences("koishop_save", Context.MODE_PRIVATE)
    private val brush = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cols = 9
    private val rows = 9
    private val buildings = mutableListOf<Building>()
    private val buyerStyles = listOf(
        BuyerStyle(Color.rgb(248, 207, 166), Color.rgb(73, 48, 34), Color.rgb(224, 94, 83), Color.rgb(58, 75, 111), Color.rgb(239, 185, 63), 0, 1),
        BuyerStyle(Color.rgb(209, 151, 112), Color.rgb(35, 30, 27), Color.rgb(68, 142, 184), Color.rgb(49, 67, 62), Color.rgb(211, 91, 73), 1, 2),
        BuyerStyle(Color.rgb(232, 180, 140), Color.rgb(164, 105, 58), Color.rgb(128, 91, 169), Color.rgb(73, 62, 91), Color.rgb(227, 192, 116), 2, 3),
        BuyerStyle(Color.rgb(153, 101, 73), Color.rgb(31, 27, 25), Color.rgb(236, 174, 66), Color.rgb(61, 74, 91), Color.rgb(84, 151, 124), 3, 0),
        BuyerStyle(Color.rgb(250, 218, 186), Color.rgb(190, 139, 83), Color.rgb(91, 164, 112), Color.rgb(91, 70, 56), Color.rgb(197, 104, 79), 4, 4),
        BuyerStyle(Color.rgb(190, 129, 91), Color.rgb(44, 34, 29), Color.rgb(215, 105, 147), Color.rgb(53, 64, 93), Color.rgb(232, 204, 130), 1, 1),
        BuyerStyle(Color.rgb(235, 190, 153), Color.rgb(86, 61, 44), Color.rgb(70, 111, 170), Color.rgb(97, 73, 53), Color.rgb(201, 115, 62), 2, 2),
        BuyerStyle(Color.rgb(126, 81, 59), Color.rgb(24, 23, 24), Color.rgb(218, 218, 210), Color.rgb(51, 57, 68), Color.rgb(91, 157, 184), 0, 3),
        BuyerStyle(Color.rgb(245, 202, 166), Color.rgb(224, 176, 99), Color.rgb(99, 177, 177), Color.rgb(80, 66, 107), Color.rgb(223, 105, 88), 3, 2),
        BuyerStyle(Color.rgb(218, 164, 127), Color.rgb(48, 39, 34), Color.rgb(177, 104, 81), Color.rgb(54, 82, 67), Color.rgb(235, 189, 74), 4, 0),
        BuyerStyle(Color.rgb(246, 214, 181), Color.rgb(115, 75, 45), Color.rgb(101, 129, 190), Color.rgb(67, 68, 75), Color.rgb(157, 112, 177), 2, 4),
        BuyerStyle(Color.rgb(177, 119, 84), Color.rgb(27, 24, 23), Color.rgb(231, 133, 66), Color.rgb(66, 60, 53), Color.rgb(87, 154, 112), 1, 3),
        BuyerStyle(Color.rgb(239, 192, 158), Color.rgb(105, 67, 49), Color.rgb(197, 95, 108), Color.rgb(75, 87, 109), Color.rgb(220, 177, 93), 0, 2),
        BuyerStyle(Color.rgb(144, 93, 68), Color.rgb(39, 31, 28), Color.rgb(85, 154, 119), Color.rgb(81, 59, 78), Color.rgb(220, 122, 79), 4, 1),
        BuyerStyle(Color.rgb(251, 222, 192), Color.rgb(156, 102, 54), Color.rgb(104, 137, 172), Color.rgb(75, 76, 69), Color.rgb(217, 102, 141), 3, 4),
        BuyerStyle(Color.rgb(204, 144, 107), Color.rgb(36, 30, 28), Color.rgb(181, 159, 83), Color.rgb(55, 77, 92), Color.rgb(84, 151, 155), 2, 2)
    )

    private var cash = 15_000
    private var stock = 120
    private var day = 1
    private var reputation = 3
    private var staff = 2
    private var nextId = 1
    private var mode = GameMode.MOVE
    private var selectedId: Int? = null
    private var selectedBuildType = BuildingType.SHELF
    private var dragging = false
    private var dragOffsetX = 0
    private var dragOffsetY = 0
    private var notice = "Selamat datang! Atur supermarket pertamamu."
    private var density = resources.displayMetrics.density
    private var screenW = 360f
    private var screenH = 740f

    init {
        isFocusable = true
        loadState()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        density = resources.displayMetrics.density
        screenW = width / density
        screenH = height / density
        canvas.save()
        canvas.scale(density, density)
        canvas.drawColor(Color.rgb(245, 241, 230))
        drawHeader(canvas)
        drawNotice(canvas)
        val board = boardLayout()
        drawBoard(canvas, board)
        drawBuildings(canvas, board)
        drawCustomers(canvas, board)
        drawFooter(canvas)
        canvas.restore()
        postInvalidateDelayed(350L)
    }

    private fun drawHeader(canvas: Canvas) {
        brush.color = Color.rgb(21, 61, 54)
        canvas.drawRect(0f, 0f, screenW, 116f, brush)
        drawText(canvas, "KOI MARKET", 18f, 30f, 21f, Color.WHITE, true, Paint.Align.LEFT)
        drawText(canvas, "SUPERMARKET MANAGER", 19f, 49f, 8f, Color.rgb(187, 218, 201), true, Paint.Align.LEFT)
        drawText(canvas, "HARI $day", screenW - 18f, 31f, 12f, Color.rgb(255, 226, 164), true, Paint.Align.RIGHT)

        val gap = 7f
        val margin = 12f
        val cardW = (screenW - margin * 2f - gap * 3f) / 4f
        val top = 62f
        val values = listOf(
            "UANG" to compactNumber(cash),
            "STOK" to "$stock unit",
            "REPUTASI" to "$reputation / 10",
            "STAF" to "$staff orang"
        )
        values.forEachIndexed { index, pair ->
            val left = margin + index * (cardW + gap)
            brush.color = Color.rgb(39, 83, 73)
            canvas.drawRoundRect(RectF(left, top, left + cardW, top + 42f), 8f, 8f, brush)
            drawText(canvas, pair.first, left + 7f, top + 13f, 7f, Color.rgb(180, 211, 193), true, Paint.Align.LEFT)
            drawText(canvas, pair.second, left + 7f, top + 31f, 10f, Color.WHITE, true, Paint.Align.LEFT)
        }
    }

    private fun drawNotice(canvas: Canvas) {
        val text = if (notice.length > 76) notice.take(73) + "..." else notice
        brush.color = Color.rgb(255, 249, 231)
        canvas.drawRoundRect(RectF(12f, 120f, screenW - 12f, 143f), 7f, 7f, brush)
        drawText(canvas, text, screenW / 2f, 135f, 8f, Color.rgb(92, 82, 61), false)
    }

    private fun boardLayout(): BoardLayout {
        val areaTop = 151f
        val areaBottom = screenH - 160f
        val areaHeight = max(90f, areaBottom - areaTop)
        val cell = min((screenW - 28f) / cols, (areaHeight - 12f) / rows).coerceAtLeast(22f)
        val size = cell * cols
        return BoardLayout((screenW - size) / 2f, areaTop + (areaHeight - size) / 2f, cell, size)
    }

    private fun drawBoard(canvas: Canvas, board: BoardLayout) {
        brush.color = Color.rgb(220, 211, 190)
        canvas.drawRoundRect(RectF(board.left - 5f, board.top - 5f, board.left + board.size + 5f, board.top + board.size + 5f), 12f, 12f, brush)
        for (y in 0 until rows) for (x in 0 until cols) {
            val l = board.left + x * board.cell
            val t = board.top + y * board.cell
            brush.color = if ((x + y) % 2 == 0) Color.rgb(239, 230, 210) else Color.rgb(234, 224, 202)
            canvas.drawRect(l, t, l + board.cell, t + board.cell, brush)
            brush.color = Color.rgb(225, 215, 193)
            brush.style = Paint.Style.STROKE
            brush.strokeWidth = 0.6f
            canvas.drawRect(l, t, l + board.cell, t + board.cell, brush)
            brush.style = Paint.Style.FILL
        }
        brush.color = Color.rgb(145, 132, 107)
        brush.style = Paint.Style.STROKE
        brush.strokeWidth = 1.5f
        canvas.drawRoundRect(RectF(board.left, board.top, board.left + board.size, board.top + board.size), 2f, 2f, brush)
        brush.style = Paint.Style.FILL
    }

    private fun drawBuildings(canvas: Canvas, board: BoardLayout) {
        buildings.forEach { b ->
            val left = board.left + b.x * board.cell
            val top = board.top + b.y * board.cell
            val right = left + b.width * board.cell
            val bottom = top + b.height * board.cell
            val inset = max(2f, board.cell * 0.07f)
            val rect = RectF(left + inset, top + inset, right - inset, bottom - inset)

            brush.color = Color.argb(45, 45, 40, 28)
            canvas.drawRoundRect(RectF(rect.left + 2f, rect.top + 3f, rect.right + 2f, rect.bottom + 3f), 6f, 6f, brush)
            brush.color = b.type.color
            canvas.drawRoundRect(rect, 6f, 6f, brush)

            when (b.type) {
                BuildingType.SHELF -> {
                    for (i in 1..3) {
                        val lineY = rect.top + rect.height() * i / 4f
                        brush.color = b.type.detailColor
                        canvas.drawRoundRect(RectF(rect.left + 4f, lineY - 2f, rect.right - 4f, lineY + 2f), 2f, 2f, brush)
                    }
                    drawText(canvas, "RAK", rect.centerX(), rect.bottom - 4f, 7f, Color.rgb(79, 55, 30), true)
                }
                BuildingType.FRIDGE -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 5f, rect.top + 5f, rect.right - 5f, rect.bottom - 5f), 4f, 4f, brush)
                    brush.color = Color.rgb(97, 161, 189)
                    canvas.drawRect(rect.centerX() - 1f, rect.top + 7f, rect.centerX() + 1f, rect.bottom - 7f, brush)
                    drawText(canvas, "DINGIN", rect.centerX(), rect.bottom - 4f, 6f, Color.rgb(28, 76, 97), true)
                }
                BuildingType.CHECKOUT -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 4f, rect.top + 5f, rect.right - 4f, rect.bottom - 5f), 5f, 5f, brush)
                    brush.color = Color.rgb(74, 66, 58)
                    canvas.drawRoundRect(RectF(rect.right - 14f, rect.top + 7f, rect.right - 6f, rect.top + 14f), 2f, 2f, brush)
                    drawText(canvas, "KASIR", rect.centerX(), rect.bottom - 4f, 7f, Color.rgb(91, 48, 40), true)
                }
                BuildingType.BAKERY -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 4f, rect.top + 5f, rect.right - 4f, rect.bottom - 5f), 5f, 5f, brush)
                    for (i in 0..2) {
                        brush.color = Color.rgb(185, 111, 48)
                        canvas.drawCircle(rect.left + 12f + i * 11f, rect.centerY() - 2f, 3.5f, brush)
                    }
                    drawText(canvas, "ROTI", rect.centerX(), rect.bottom - 4f, 7f, Color.rgb(101, 64, 27), true)
                }
                BuildingType.STORAGE -> {
                    brush.color = b.type.detailColor
                    canvas.drawRect(rect.left + 5f, rect.top + 6f, rect.right - 5f, rect.bottom - 7f, brush)
                    brush.color = Color.rgb(125, 139, 126)
                    canvas.drawRect(rect.centerX() - 1f, rect.top + 7f, rect.centerX() + 1f, rect.bottom - 8f, brush)
                    drawText(canvas, "GUDANG", rect.centerX(), rect.bottom - 4f, 7f, Color.rgb(54, 69, 59), true)
                }
                BuildingType.ENTRANCE -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 5f, rect.top + 5f, rect.right - 5f, rect.bottom - 5f), 3f, 3f, brush)
                    drawText(canvas, "MASUK", rect.centerX(), rect.centerY() + 3f, 6f, Color.rgb(35, 86, 57), true)
                }
                BuildingType.DECOR -> {
                    brush.color = Color.rgb(53, 111, 65)
                    canvas.drawCircle(rect.centerX(), rect.centerY() - 2f, min(rect.width(), rect.height()) * 0.25f, brush)
                    brush.color = Color.rgb(115, 77, 47)
                    canvas.drawRect(rect.centerX() - 2f, rect.centerY() + 3f, rect.centerX() + 2f, rect.bottom - 4f, brush)
                }
            }

            if (b.id == selectedId) {
                brush.color = Color.rgb(255, 210, 83)
                brush.style = Paint.Style.STROKE
                brush.strokeWidth = 3f
                canvas.drawRoundRect(RectF(rect.left - 2f, rect.top - 2f, rect.right + 2f, rect.bottom + 2f), 7f, 7f, brush)
                brush.style = Paint.Style.FILL
                canvas.drawCircle(rect.right - 3f, rect.top + 3f, 4f, brush)
            }
        }
    }

    private fun drawCustomers(canvas: Canvas, board: BoardLayout) {
        val time = SystemClock.uptimeMillis() / 1000f
        val buyerCount = (9 + reputation / 2 + staff / 3).coerceIn(8, buyerStyles.size)

        for (i in 0 until buyerCount) {
            val style = buyerStyles[i]
            val phase = i.toFloat() / buyerCount
            val progress = (time * (0.075f + (i % 3) * 0.008f) + phase) % 1f
            val bob = kotlin.math.sin(time * 8f + i * 1.37f).toFloat() * 0.7f
            val wiggle = kotlin.math.sin(time * 2.2f + i * 2.1f).toFloat() * 0.08f

            val gx: Float
            val gy: Float
            val facingRight: Boolean
            when (i % 4) {
                0 -> {
                    gx = 0.2f + progress * 8.25f
                    gy = 3.35f + wiggle
                    facingRight = true
                }
                1 -> {
                    gx = 8.65f - progress * 8.25f
                    gy = 6.45f - wiggle
                    facingRight = false
                }
                2 -> {
                    gx = 1.28f + wiggle
                    gy = 2.65f + progress * 4.85f
                    facingRight = true
                }
                else -> {
                    gx = 7.82f - wiggle
                    gy = 2.65f + progress * 4.85f
                    facingRight = false
                }
            }

            val cx = board.left + (gx + 0.5f) * board.cell
            val feetY = board.top + (gy + 0.5f) * board.cell + bob
            val scale = (board.cell / 35f).coerceIn(0.88f, 1.18f)
            drawBuyer(canvas, style, cx, feetY, scale, facingRight, time, i)
        }
    }

    private fun drawBuyer(
        canvas: Canvas,
        style: BuyerStyle,
        cx: Float,
        feetY: Float,
        scale: Float,
        facingRight: Boolean,
        time: Float,
        index: Int
    ) {
        val s = scale
        val headY = feetY - 15.5f * s
        val headR = 3.15f * s
        val bodyTop = feetY - 11.5f * s
        val bodyBottom = feetY - 5.1f * s
        val step = kotlin.math.sin(time * 10f + index * 1.8f).toFloat() * 1.15f * s

        // Soft shadow and two animated legs make each buyer read as a little person.
        brush.color = Color.argb(55, 42, 48, 38)
        canvas.drawOval(RectF(cx - 4.2f * s, feetY - 1.2f * s, cx + 4.2f * s, feetY + 1.2f * s), brush)

        brush.color = style.pants
        canvas.drawRoundRect(
            RectF(cx - 2.1f * s, bodyBottom - 0.4f * s, cx - 0.45f * s, feetY + step * 0.35f),
            0.8f * s, 0.8f * s, brush
        )
        canvas.drawRoundRect(
            RectF(cx + 0.45f * s, bodyBottom - 0.4f * s, cx + 2.1f * s, feetY - step * 0.35f),
            0.8f * s, 0.8f * s, brush
        )

        // Shirt, sleeves and arms.
        brush.color = style.shirt
        canvas.drawRoundRect(
            RectF(cx - 3.35f * s, bodyTop, cx + 3.35f * s, bodyBottom),
            1.8f * s, 1.8f * s, brush
        )
        canvas.drawRect(cx - 4.1f * s, bodyTop + 1.3f * s, cx - 2.8f * s, bodyBottom - 1.1f * s, brush)
        canvas.drawRect(cx + 2.8f * s, bodyTop + 1.3f * s, cx + 4.1f * s, bodyBottom - 1.1f * s, brush)

        brush.color = style.skin
        brush.strokeWidth = 1.35f * s
        brush.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - 3.45f * s, bodyTop + 2.2f * s, cx - 4.1f * s, bodyBottom - 0.4f * s, brush)
        canvas.drawLine(cx + 3.45f * s, bodyTop + 2.2f * s, cx + 4.1f * s, bodyBottom - 0.4f * s, brush)

        // Neck and face.
        canvas.drawRoundRect(
            RectF(cx - 1.25f * s, headY + 2f * s, cx + 1.25f * s, bodyTop + 1.2f * s),
            0.7f * s, 0.7f * s, brush
        )
        canvas.drawCircle(cx, headY, headR, brush)

        // A different hair silhouette for each style.
        brush.color = style.hair
        when (style.hairStyle) {
            0 -> {
                canvas.drawOval(RectF(cx - headR, headY - headR * 0.9f, cx + headR, headY - 0.3f * s), brush)
                canvas.drawRoundRect(RectF(cx - headR, headY - 0.8f * s, cx - headR + 1.2f * s, headY + 2.7f * s), 0.7f * s, 0.7f * s, brush)
            }
            1 -> {
                canvas.drawOval(RectF(cx - headR, headY - headR, cx + headR, headY + 0.4f * s), brush)
                canvas.drawRoundRect(RectF(cx - headR - 0.1f * s, headY - 0.2f * s, cx - headR + 1.2f * s, bodyTop + 1.2f * s), 1f * s, 1f * s, brush)
                canvas.drawRoundRect(RectF(cx + headR - 1.2f * s, headY - 0.2f * s, cx + headR + 0.1f * s, bodyTop + 1.2f * s), 1f * s, 1f * s, brush)
            }
            2 -> {
                canvas.drawOval(RectF(cx - headR, headY - headR, cx + headR, headY + 0.2f * s), brush)
                val ponyX = if (facingRight) cx - headR else cx + headR
                canvas.drawCircle(ponyX, headY + 2.1f * s, 1.55f * s, brush)
            }
            3 -> {
                canvas.drawRoundRect(RectF(cx - headR - 0.4f * s, headY - headR, cx + headR + 0.4f * s, headY - 0.3f * s), 1.5f * s, 1.5f * s, brush)
                canvas.drawRect(cx - headR - 0.8f * s, headY - 0.7f * s, cx + headR + 0.8f * s, headY + 0.1f * s, brush)
            }
            else -> {
                canvas.drawCircle(cx - 1.8f * s, headY - 2.1f * s, 2f * s, brush)
                canvas.drawCircle(cx + 1.6f * s, headY - 2.2f * s, 2f * s, brush)
                canvas.drawCircle(cx, headY - 2.8f * s, 2.1f * s, brush)
            }
        }

        // Eyes and a tiny smile.
        brush.color = Color.rgb(55, 43, 37)
        canvas.drawCircle(cx - 1.15f * s, headY + 0.3f * s, 0.38f * s, brush)
        canvas.drawCircle(cx + 1.15f * s, headY + 0.3f * s, 0.38f * s, brush)
        brush.strokeWidth = 0.55f * s
        canvas.drawLine(cx - 0.7f * s, headY + 1.55f * s, cx + 0.7f * s, headY + 1.55f * s, brush)

        // Different accessories: glasses, hat badge, basket, shoulder bag or shopping bag.
        when (style.accessory) {
            1 -> {
                brush.color = style.bagColor
                canvas.drawRoundRect(RectF(cx - 6.5f * s, bodyBottom - 1.7f * s, cx - 3.5f * s, bodyBottom + 1.6f * s), 0.8f * s, 0.8f * s, brush)
                brush.color = Color.rgb(76, 59, 47)
                canvas.drawLine(cx - 6f * s, bodyTop + 1.5f * s, cx - 5.2f * s, bodyBottom - 1.2f * s, brush)
            }
            2 -> {
                val bx = if (facingRight) cx + 5f * s else cx - 8f * s
                brush.color = style.bagColor
                canvas.drawRoundRect(RectF(bx, bodyBottom - 1.3f * s, bx + 3.4f * s, bodyBottom + 2.5f * s), 0.7f * s, 0.7f * s, brush)
                brush.color = Color.rgb(247, 218, 151)
                canvas.drawCircle(bx + 1f * s, bodyBottom - 1.1f * s, 0.8f * s, brush)
                canvas.drawCircle(bx + 2.5f * s, bodyBottom - 0.9f * s, 0.7f * s, brush)
            }
            3 -> {
                brush.color = style.bagColor
                val bx = if (facingRight) cx - 6.5f * s else cx + 3.5f * s
                canvas.drawRoundRect(RectF(bx, bodyTop + 1f * s, bx + 2.7f * s, bodyBottom + 1f * s), 0.8f * s, 0.8f * s, brush)
                brush.color = Color.rgb(66, 61, 55)
                canvas.drawLine(bx + 0.3f * s, bodyTop + 0.5f * s, bx + 2.4f * s, bodyTop + 0.5f * s, brush)
            }
            4 -> {
                brush.color = Color.rgb(54, 54, 50)
                canvas.drawCircle(cx - 1.2f * s, headY + 0.1f * s, 1.15f * s, brush)
                canvas.drawCircle(cx + 1.2f * s, headY + 0.1f * s, 1.15f * s, brush)
                canvas.drawLine(cx - 0.1f * s, headY + 0.1f * s, cx + 0.1f * s, headY + 0.1f * s, brush)
            }
        }

        // A little shirt detail makes two buyers with similar colors easier to tell apart.
        if (index % 3 == 0) {
            brush.color = Color.argb(150, 255, 255, 255)
            canvas.drawRect(cx - 0.45f * s, bodyTop + 1.1f * s, cx + 0.45f * s, bodyBottom - 1.1f * s, brush)
        }
    }

    private fun drawFooter(canvas: Canvas) {
        val primaryTop = screenH - 150f
        val secondaryTop = screenH - 91f
        brush.color = Color.rgb(248, 245, 236)
        canvas.drawRect(0f, primaryTop - 9f, screenW, screenH, brush)
        drawButtonRow(canvas, listOf("GESER", "BANGUN", "STOK", "STAF", "HARI +"), primaryTop, 48f,
            listOf(mode == GameMode.MOVE, mode == GameMode.BUILD, mode == GameMode.STOCK, mode == GameMode.STAFF, false))
        val labels = when (mode) {
            GameMode.MOVE -> listOf("PUTAR", "JUAL", "SELESAI")
            GameMode.BUILD -> listOf("RAK", "KULKAS", "KASIR", "ROTI", "GUDANG")
            GameMode.STOCK -> listOf("ISI STOK", "PROMOSI", "SELESAI")
            GameMode.STAFF -> listOf("REKRUT", "PELATIHAN", "SELESAI")
        }
        drawButtonRow(canvas, labels, secondaryTop, 66f, emptyList())
        val instruction = when (mode) {
            GameMode.MOVE -> "Pilih bangunan, lalu seret ke petak baru."
            GameMode.BUILD -> "Pilih bangunan di bawah, lalu ketuk petak kosong."
            GameMode.STOCK -> "Kelola persediaan dan tarik lebih banyak pelanggan."
            GameMode.STAFF -> "Tambah staf agar pelayanan dan kapasitas meningkat."
        }
        drawText(canvas, instruction, screenW / 2f, screenH - 5f, 8f, Color.rgb(98, 99, 88))
    }

    private fun drawButtonRow(canvas: Canvas, labels: List<String>, top: Float, height: Float, active: List<Boolean>) {
        val margin = 9f
        val gap = 5f
        val buttonW = (screenW - margin * 2f - gap * (labels.size - 1)) / labels.size
        labels.forEachIndexed { index, label ->
            val left = margin + index * (buttonW + gap)
            val isActive = active.getOrNull(index) == true
            brush.color = if (isActive) Color.rgb(36, 91, 76) else Color.rgb(229, 220, 202)
            canvas.drawRoundRect(RectF(left, top, left + buttonW, top + height), 9f, 9f, brush)
            drawText(canvas, label, left + buttonW / 2f, top + height / 2f + 4f, 9f,
                if (isActive) Color.WHITE else Color.rgb(67, 70, 59), true)
        }
    }

    private fun drawText(
        canvas: Canvas, text: String, x: Float, y: Float, size: Float, color: Int,
        bold: Boolean = false, align: Paint.Align = Paint.Align.CENTER
    ) {
        brush.color = color
        brush.textSize = size
        brush.textAlign = align
        brush.typeface = if (bold) android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
        else android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        brush.style = Paint.Style.FILL
        canvas.drawText(text, x, y, brush)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x / density
        val y = event.y / density
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (y >= screenH - 150f && y < screenH - 99f) {
                    handlePrimaryButton(x)
                    return true
                }
                if (y >= screenH - 96f) {
                    handleSecondaryButton(x)
                    return true
                }
                val cell = pointToCell(x, y)
                if (cell != null) {
                    when (mode) {
                        GameMode.BUILD -> placeBuilding(selectedBuildType, cell.first, cell.second)
                        GameMode.MOVE -> {
                            val b = findBuildingAt(cell.first, cell.second)
                            selectedId = b?.id
                            if (b != null) {
                                dragging = true
                                dragOffsetX = cell.first - b.x
                                dragOffsetY = cell.second - b.y
                            } else dragging = false
                            invalidate()
                        }
                        GameMode.STOCK, GameMode.STAFF -> Unit
                    }
                    return true
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragging && mode == GameMode.MOVE) {
                    val cell = pointToCell(x, y)
                    val b = buildings.firstOrNull { it.id == selectedId }
                    if (cell != null && b != null) {
                        val newX = cell.first - dragOffsetX
                        val newY = cell.second - dragOffsetY
                        if (canPlace(b, newX, newY)) {
                            b.x = newX
                            b.y = newY
                            invalidate()
                        }
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (dragging) {
                    dragging = false
                    saveState()
                    invalidate()
                    return true
                }
            }
        }
        return true
    }

    private fun handlePrimaryButton(x: Float) {
        val margin = 9f
        val gap = 5f
        val buttonW = (screenW - margin * 2f - gap * 4f) / 5f
        val index = floor((x - margin) / (buttonW + gap)).toInt().coerceIn(0, 4)
        when (index) {
            0 -> { mode = GameMode.MOVE; notice = "Mode geser: sentuh dan tarik bangunan." }
            1 -> { mode = GameMode.BUILD; selectedBuildType = BuildingType.SHELF; notice = "Pilih bangunan, lalu ketuk petak kosong." }
            2 -> { mode = GameMode.STOCK; notice = "Stok tersedia: $stock unit." }
            3 -> { mode = GameMode.STAFF; notice = "Tim saat ini: $staff staf." }
            4 -> advanceDay()
        }
        invalidate()
    }

    private fun handleSecondaryButton(x: Float) {
        val labels = when (mode) {
            GameMode.MOVE -> listOf("PUTAR", "JUAL", "SELESAI")
            GameMode.BUILD -> listOf("RAK", "KULKAS", "KASIR", "ROTI", "GUDANG")
            GameMode.STOCK -> listOf("ISI STOK", "PROMOSI", "SELESAI")
            GameMode.STAFF -> listOf("REKRUT", "PELATIHAN", "SELESAI")
        }
        val margin = 9f
        val gap = 5f
        val buttonW = (screenW - margin * 2f - gap * (labels.size - 1)) / labels.size
        val index = floor((x - margin) / (buttonW + gap)).toInt().coerceIn(0, labels.lastIndex)
        when (mode) {
            GameMode.MOVE -> when (index) {
                0 -> rotateSelected()
                1 -> sellSelected()
                else -> { selectedId = null; notice = "Pilihan bangunan dibersihkan." }
            }
            GameMode.BUILD -> {
                selectedBuildType = when (index) {
                    0 -> BuildingType.SHELF
                    1 -> BuildingType.FRIDGE
                    2 -> BuildingType.CHECKOUT
                    3 -> BuildingType.BAKERY
                    else -> BuildingType.STORAGE
                }
                notice = "${selectedBuildType.title} dipilih. Ketuk lokasi untuk membangun."
            }
            GameMode.STOCK -> when (index) {
                0 -> restock()
                1 -> runPromotion()
                else -> mode = GameMode.MOVE
            }
            GameMode.STAFF -> when (index) {
                0 -> hireStaff()
                1 -> trainStaff()
                else -> mode = GameMode.MOVE
            }
        }
        invalidate()
    }

    private fun pointToCell(x: Float, y: Float): Pair<Int, Int>? {
        val board = boardLayout()
        if (x < board.left || y < board.top || x >= board.left + board.size || y >= board.top + board.size) return null
        val gx = floor((x - board.left) / board.cell).toInt()
        val gy = floor((y - board.top) / board.cell).toInt()
        return if (gx in 0 until cols && gy in 0 until rows) gx to gy else null
    }

    private fun findBuildingAt(x: Int, y: Int): Building? = buildings.asReversed().firstOrNull {
        x >= it.x && x < it.x + it.width && y >= it.y && y < it.y + it.height
    }

    private fun canPlace(b: Building, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x + b.width > cols || y + b.height > rows) return false
        return buildings.none { other ->
            other.id != b.id && x < other.x + other.width && x + b.width > other.x &&
                y < other.y + other.height && y + b.height > other.y
        }
    }

    private fun placeBuilding(type: BuildingType, x: Int, y: Int) {
        val b = Building(nextId, type, x, y)
        if (cash < type.cost) notice = "Uang belum cukup untuk ${type.title}."
        else if (!canPlace(b, x, y)) notice = "Lokasi terhalang. Pilih petak yang kosong."
        else {
            cash -= type.cost
            buildings.add(b)
            selectedId = b.id
            nextId++
            notice = "${type.title} berhasil dibangun."
            saveState()
        }
        invalidate()
    }

    private fun rotateSelected() {
        val b = buildings.firstOrNull { it.id == selectedId }
        if (b == null) { notice = "Pilih bangunan dulu untuk memutarnya."; return }
        val old = b.rotation
        b.rotation = (b.rotation + 1) % 2
        if (canPlace(b, b.x, b.y)) {
            notice = "${b.type.title} diputar."
            saveState()
        } else {
            b.rotation = old
            notice = "Tidak bisa diputar karena ruangnya terhalang."
        }
    }

    private fun sellSelected() {
        val b = buildings.firstOrNull { it.id == selectedId }
        if (b == null || b.type == BuildingType.ENTRANCE) { notice = "Pilih bangunan yang bisa dijual."; return }
        val refund = b.type.cost / 2
        buildings.remove(b)
        selectedId = null
        cash += refund
        notice = "${b.type.title} dijual. Kamu mendapat Rp $refund."
        saveState()
    }

    private fun restock() {
        if (cash < 1_000) { notice = "Uang tidak cukup untuk membeli stok."; return }
        cash -= 1_000
        stock = min(999, stock + 80)
        notice = "Stok bertambah 80 unit."
        saveState()
    }

    private fun runPromotion() {
        if (cash < 600) { notice = "Uang tidak cukup untuk promosi."; return }
        cash -= 600
        reputation = min(10, reputation + 1)
        notice = "Promosi berhasil! Reputasi naik."
        saveState()
    }

    private fun hireStaff() {
        if (cash < 1_500) { notice = "Uang tidak cukup untuk merekrut staf."; return }
        cash -= 1_500
        staff = min(20, staff + 1)
        notice = "Satu staf baru bergabung."
        saveState()
    }

    private fun trainStaff() {
        if (cash < 900) { notice = "Uang tidak cukup untuk pelatihan."; return }
        cash -= 900
        reputation = min(10, reputation + 1)
        notice = "Pelayanan meningkat. Reputasi naik."
        saveState()
    }

    private fun advanceDay() {
        val shelves = buildings.count { it.type == BuildingType.SHELF }
        val fridges = buildings.count { it.type == BuildingType.FRIDGE }
        val bakeries = buildings.count { it.type == BuildingType.BAKERY }
        val checkouts = buildings.count { it.type == BuildingType.CHECKOUT }
        val potential = 8 + reputation * 3 + shelves * 4 + fridges * 2 + bakeries * 3
        val capacity = 5 + checkouts * 9 + staff * 3
        val served = min(potential, capacity)
        val sold = min(stock, served * 2)
        val revenue = sold * 85 + bakeries * 150 + fridges * 70
        val wages = staff * 75
        val operating = buildings.size * 18 + 100
        val profit = revenue - wages - operating

        cash += profit
        stock -= sold
        if (served < potential) reputation = max(1, reputation - 1)
        else if (stock > 0) reputation = min(10, reputation + 1)
        val completedDay = day
        day++
        val sign = if (profit >= 0) "+" else "-"
        notice = "Hari $completedDay: $served pelanggan, $sold unit terjual. Hasil $sign Rp ${kotlin.math.abs(profit)}."
        if (stock < 20) notice += " Stok menipis!"
        saveState()
    }

    private fun compactNumber(value: Int): String = when {
        value >= 1_000_000 -> String.format(Locale.US, "%.1f jt", value / 1_000_000f)
        value >= 10_000 -> String.format(Locale.US, "%.1f rb", value / 1_000f)
        else -> "Rp $value"
    }

    private fun saveState() {
        val packed = buildings.joinToString(";") {
            listOf(it.id, it.type.name, it.x, it.y, it.rotation).joinToString(",")
        }
        prefs.edit().putInt("cash", cash).putInt("stock", stock).putInt("day", day)
            .putInt("reputation", reputation).putInt("staff", staff).putInt("next_id", nextId)
            .putString("buildings", packed).apply()
    }

    private fun loadState() {
        cash = prefs.getInt("cash", 15_000)
        stock = prefs.getInt("stock", 120)
        day = prefs.getInt("day", 1)
        reputation = prefs.getInt("reputation", 3)
        staff = prefs.getInt("staff", 2)
        nextId = prefs.getInt("next_id", 1)
        val packed = prefs.getString("buildings", null)
        if (packed.isNullOrBlank()) {
            createStarterStore()
            saveState()
            return
        }
        packed.split(";").forEach { item ->
            val parts = item.split(",")
            if (parts.size == 5) try {
                val b = Building(parts[0].toInt(), BuildingType.valueOf(parts[1]), parts[2].toInt(), parts[3].toInt(), parts[4].toInt())
                if (canPlace(b, b.x, b.y)) buildings.add(b)
            } catch (_: IllegalArgumentException) {
                // Skip an invalid save entry instead of crashing on startup.
            }
        }
        if (buildings.isEmpty()) createStarterStore()
        nextId = max(nextId, (buildings.maxOfOrNull { it.id } ?: 0) + 1)
    }

    private fun createStarterStore() {
        buildings.clear()
        buildings.add(Building(nextId++, BuildingType.STORAGE, 0, 0))
        buildings.add(Building(nextId++, BuildingType.SHELF, 2, 2))
        buildings.add(Building(nextId++, BuildingType.SHELF, 5, 2))
        buildings.add(Building(nextId++, BuildingType.FRIDGE, 0, 5))
        buildings.add(Building(nextId++, BuildingType.BAKERY, 5, 5))
        buildings.add(Building(nextId++, BuildingType.CHECKOUT, 3, 7))
        buildings.add(Building(nextId++, BuildingType.ENTRANCE, 7, 8))
    }
}
