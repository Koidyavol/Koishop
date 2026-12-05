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

private enum class GameMode { MOVE, BUILD, STOCK, STAFF, BUSINESS }
private enum class ProductCategory(val label: String, val shortName: String, val basePrice: Int) {
    GROCERY("Sembako", "SEMB", 120), PRODUCE("Buah & sayur", "BUAH", 95),
    DRINKS("Minuman", "MINUM", 140), HOUSEHOLD("Rumah tangga", "RUMAH", 210),
    CLEANING("Kebersihan", "BERSIH", 185), BAKERY("Roti", "ROTI", 130)
}
private fun defaultCategory(type: BuildingType): ProductCategory = when (type) {
    BuildingType.FRIDGE -> ProductCategory.DRINKS
    BuildingType.BAKERY -> ProductCategory.BAKERY
    else -> ProductCategory.GROCERY
}
private enum class BuyerState { WALK_TO_SHELF, BROWSING, WALK_TO_CHECKOUT, QUEUE, PAYING, WALK_TO_EXIT }
private enum class StaffRole(val label: String, val salary: Int, val cost: Int, val icon: String) {
    CASHIER("Kasir", 95, 1500, "K"), STOCKER("Pengisi stok", 85, 1350, "G"),
    CLEANER("Kebersihan", 70, 1100, "B"), MANAGER("Manajer", 140, 3500, "M")
}
private data class StaffMember(val id: Int, val role: StaffRole, var level: Int = 1)
private data class DailyEvent(
    val title: String, val description: String, val visitorBonus: Float = 1f,
    val revenueBonus: Float = 1f, val stockerPenalty: Boolean = false
)
private data class Buyer(
    val id: Int, val styleIndex: Int, val floor: Int, var x: Float, var y: Float,
    var state: BuyerState, var money: Int, var preferredCategory: ProductCategory,
    var basketValue: Int = 0, var basketItems: Int = 0, var wantsMore: Int = 1,
    var patience: Float = 18f, var timer: Float = 0f, var targetBuildingId: Int? = null,
    var path: List<Pair<Int, Int>> = emptyList(), var pathIndex: Int = 0,
    var facingRight: Boolean = true, val visitedShelves: MutableSet<Int> = mutableSetOf()
)

private enum class BuildingType(
    val title: String, val shortName: String, val cost: Int,
    val baseWidth: Int, val baseHeight: Int, val color: Int, val detailColor: Int
) {
    ENTRANCE("Pintu masuk", "PINTU", 0, 1, 1, Color.rgb(75, 155, 112), Color.rgb(226, 245, 218)),
    STAIRS("Tangga", "LT", 3200, 1, 1, Color.rgb(105, 137, 128), Color.rgb(214, 231, 221)),
    SHELF("Rak barang", "RAK", 850, 1, 1, Color.rgb(210, 151, 77), Color.rgb(255, 224, 157)),
    FRIDGE("Kulkas", "DINGIN", 1_250, 1, 2, Color.rgb(92, 155, 190), Color.rgb(207, 237, 246)),
    CHECKOUT("Kasir", "KASIR", 1_100, 2, 1, Color.rgb(205, 113, 91), Color.rgb(255, 220, 192)),
    BAKERY("Toko roti", "ROTI", 1_800, 2, 1, Color.rgb(202, 151, 71), Color.rgb(255, 231, 175)),
    STORAGE("Gudang", "GUDANG", 2_500, 2, 2, Color.rgb(119, 132, 125), Color.rgb(221, 226, 215)),
    DECOR("Tanaman", "HIASAN", 450, 1, 1, Color.rgb(93, 151, 96), Color.rgb(203, 230, 184))
}

private data class Building(
    val id: Int, val type: BuildingType, var x: Int, var y: Int, var rotation: Int = 0,
    var floor: Int = 0, var category: ProductCategory = defaultCategory(type),
    var inventory: Int = 0, var sellPrice: Int = category.basePrice
) {
    val width: Int get() = if (rotation % 2 == 0) type.baseWidth else type.baseHeight
    val height: Int get() = if (rotation % 2 == 0) type.baseHeight else type.baseWidth
    val sellsProducts: Boolean get() = type == BuildingType.SHELF || type == BuildingType.FRIDGE || type == BuildingType.BAKERY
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
    private var expansionLevel = 0
    private var floorCount = 1
    private var activeFloor = 0
    private val cols: Int get() = 9 + expansionLevel * 2
    private val rows: Int get() = 9 + expansionLevel * 2
    private val buildings = mutableListOf<Building>()
    private val buyers = mutableListOf<Buyer>()
    private val employees = mutableListOf<StaffMember>()
    private var nextBuyerId = 1
    private var nextEmployeeId = 1
    private var spawnTimer = 1.2f
    private var restockTimer = 0f
    private var lastFrameTime = 0L
    private var dayRevenue = 0
    private var totalRevenue = 0L
    private var totalCustomers = 0
    private var servedToday = 0
    private var storeLevel = 1
    private var experience = 0
    private var missionProgress = 0
    private var missionTarget = 5
    private var branchCount = 0
    private var event = DailyEvent("Hari biasa", "Pelanggan datang seperti biasanya.")
    private var unhappyCustomers = 0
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
    private var stock = 180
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
        updateSimulation()
        drawHeader(canvas)
        drawNotice(canvas)
        val board = boardLayout()
        drawBoard(canvas, board)
        drawBuildings(canvas, board)
        drawCustomers(canvas, board)
        drawEmployees(canvas, board)
        drawFooter(canvas)
        canvas.restore()
        postInvalidateDelayed(90L)
    }

    private fun drawHeader(canvas: Canvas) {
        brush.color = Color.rgb(21, 61, 54)
        canvas.drawRect(0f, 0f, screenW, 116f, brush)
        drawText(canvas, "KOI MARKET", 18f, 30f, 21f, Color.WHITE, true, Paint.Align.LEFT)
        drawText(canvas, "SUPERMARKET MANAGER", 19f, 49f, 8f, Color.rgb(187, 218, 201), true, Paint.Align.LEFT)
        drawText(canvas, "HARI $day", screenW - 18f, 31f, 12f, Color.rgb(255, 226, 164), true, Paint.Align.RIGHT)
        drawText(canvas, "LV $storeLevel  •  LT ${activeFloor + 1}", screenW - 18f, 47f, 7f, Color.rgb(187, 218, 201), true, Paint.Align.RIGHT)

        val gap = 7f
        val margin = 12f
        val cardW = (screenW - margin * 2f - gap * 3f) / 4f
        val top = 62f
        val values = listOf(
            "UANG" to compactNumber(cash),
            "STOK" to "${totalAvailableStock()} unit",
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
        buildings.filter { it.floor == activeFloor }.forEach { b ->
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
                    drawText(canvas, b.category.shortName, rect.centerX(), rect.bottom - 4f, 6f, Color.rgb(79, 55, 30), true)
                    drawText(canvas, "${b.inventory}", rect.centerX(), rect.top + 9f, 6f, Color.rgb(79, 55, 30), true)
                }
                BuildingType.FRIDGE -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 5f, rect.top + 5f, rect.right - 5f, rect.bottom - 5f), 4f, 4f, brush)
                    brush.color = Color.rgb(97, 161, 189)
                    canvas.drawRect(rect.centerX() - 1f, rect.top + 7f, rect.centerX() + 1f, rect.bottom - 7f, brush)
                    drawText(canvas, "${b.inventory}", rect.centerX(), rect.bottom - 4f, 6f, Color.rgb(28, 76, 97), true)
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
                    drawText(canvas, "${b.inventory}", rect.centerX(), rect.bottom - 4f, 6f, Color.rgb(101, 64, 27), true)
                }
                BuildingType.STORAGE -> {
                    brush.color = b.type.detailColor
                    canvas.drawRect(rect.left + 5f, rect.top + 6f, rect.right - 5f, rect.bottom - 7f, brush)
                    brush.color = Color.rgb(125, 139, 126)
                    canvas.drawRect(rect.centerX() - 1f, rect.top + 7f, rect.centerX() + 1f, rect.bottom - 8f, brush)
                    drawText(canvas, "GUDANG", rect.centerX(), rect.bottom - 4f, 7f, Color.rgb(54, 69, 59), true)
                }
                BuildingType.ENTRANCE, BuildingType.STAIRS -> {
                    brush.color = b.type.detailColor
                    canvas.drawRoundRect(RectF(rect.left + 5f, rect.top + 5f, rect.right - 5f, rect.bottom - 5f), 3f, 3f, brush)
                    drawText(canvas, if (b.type == BuildingType.ENTRANCE) "MASUK" else "LT", rect.centerX(), rect.centerY() + 3f, 6f, Color.rgb(35, 86, 57), true)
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
        buyers.filter { it.floor == activeFloor }.forEach { buyer ->
            val style = buyerStyles[buyer.styleIndex % buyerStyles.size]
            val bob = kotlin.math.sin(time * 8f + buyer.id * 1.37f).toFloat() * 0.45f
            val cx = board.left + (buyer.x + 0.5f) * board.cell
            val feetY = board.top + (buyer.y + 0.5f) * board.cell + bob
            val scale = (board.cell / 35f).coerceIn(0.78f, 1.18f)
            drawBuyer(canvas, style, cx, feetY, scale, buyer.facingRight, time, buyer.id)
            if (buyer.state == BuyerState.BROWSING) {
                brush.color = Color.rgb(255, 249, 224)
                canvas.drawCircle(cx + 5f, feetY - 25f, 5f, brush)
                drawText(canvas, "!", cx + 5f, feetY - 23f, 7f, Color.rgb(126, 83, 42), true)
            }
            if (buyer.basketItems > 0) {
                brush.color = Color.rgb(181, 128, 58)
                canvas.drawRoundRect(RectF(cx + 4f, feetY - 8f, cx + 8f, feetY - 3f), 1f, 1f, brush)
            }
        }
    }

    private fun drawEmployees(canvas: Canvas, board: BoardLayout) {
        val time = SystemClock.uptimeMillis() / 1000f
        employees.forEachIndexed { index, employee ->
            val target = buildings.firstOrNull {
                it.floor == activeFloor && when (employee.role) {
                    StaffRole.CASHIER -> it.type == BuildingType.CHECKOUT
                    StaffRole.STOCKER -> it.type == BuildingType.STORAGE || it.sellsProducts
                    StaffRole.CLEANER -> it.type == BuildingType.DECOR || it.type == BuildingType.SHELF
                    StaffRole.MANAGER -> it.type == BuildingType.ENTRANCE || it.type == BuildingType.STAIRS
                }
            } ?: return@forEachIndexed
            val cell = when (employee.role) {
                StaffRole.CASHIER -> target.x to (target.y + target.height)
                StaffRole.STOCKER -> (target.x + target.width) to target.y
                StaffRole.CLEANER -> target.x to (target.y + target.height)
                StaffRole.MANAGER -> (target.x - 1) to target.y
            }
            if (cell.first !in 0 until cols || cell.second !in 0 until rows || !isWalkable(cell.first, cell.second, activeFloor)) return@forEachIndexed
            val cx = board.left + (cell.first + 0.5f) * board.cell
            val feetY = board.top + (cell.second + 0.5f) * board.cell + kotlin.math.sin(time * 5f + index).toFloat() * 0.25f
            val style = buyerStyles[(employee.id + 4) % buyerStyles.size]
            drawBuyer(canvas, style, cx, feetY, (board.cell / 35f).coerceIn(0.78f, 1.08f), true, time, employee.id + 30)
            brush.color = Color.rgb(255, 249, 224)
            canvas.drawCircle(cx + 5f, feetY - 19f, 4f, brush)
            drawText(canvas, employee.role.icon, cx + 5f, feetY - 17.5f, 5f, Color.rgb(54, 73, 58), true)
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

    override fun onDetachedFromWindow() {
        saveState()
        super.onDetachedFromWindow()
    }

    private fun drawFooter(canvas: Canvas) {
        val primaryTop = screenH - 150f
        val secondaryTop = screenH - 91f
        brush.color = Color.rgb(248, 245, 236)
        canvas.drawRect(0f, primaryTop - 9f, screenW, screenH, brush)
        drawButtonRow(canvas, listOf("GESER", "BANGUN", "STOK", "STAF", "BISNIS"), primaryTop, 48f,
            listOf(mode == GameMode.MOVE, mode == GameMode.BUILD, mode == GameMode.STOCK, mode == GameMode.STAFF, false))
        val labels = when (mode) {
            GameMode.MOVE -> listOf("PUTAR", "JUAL", "SELESAI")
            GameMode.BUILD -> listOf("RAK", "KULKAS", "KASIR", "ROTI", "GUDANG")
            GameMode.STOCK -> listOf("ORDER", "JENIS", "HARGA -", "HARGA +", "SELESAI")
            GameMode.STAFF -> listOf("KASIR", "GUDANG", "BERSIH", "MANAJER", "LATIH")
            GameMode.BUSINESS -> listOf("HARI +", "AREA +", "LANTAI", "PROMO", "CABANG")
        }
        drawButtonRow(canvas, labels, secondaryTop, 66f, emptyList())
        val instruction = when (mode) {
            GameMode.MOVE -> "Pilih bangunan, lalu seret ke petak baru."
            GameMode.BUILD -> "Pilih bangunan di bawah, lalu ketuk petak kosong."
            GameMode.STOCK -> "Kelola persediaan dan tarik lebih banyak pelanggan."
            GameMode.STAFF -> "Rekrut pegawai sesuai tugasnya; pelatihan meningkatkan kemampuan."
            GameMode.BUSINESS -> "Naikkan level, perluas lahan, tambah lantai, dan buka cabang."
        }
        drawText(canvas, "LV $storeLevel  •  MISI $missionProgress/$missionTarget  •  CABANG $branchCount", screenW / 2f, screenH - 5f, 7f, Color.rgb(98, 99, 88))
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
                        GameMode.STOCK -> {
                            selectedId = findBuildingAt(cell.first, cell.second)?.id
                            val selected = buildings.firstOrNull { it.id == selectedId }
                            notice = if (selected?.sellsProducts == true) {
                                "${selected.category.label}: ${selected.inventory} unit • Harga Rp ${selected.sellPrice}"
                            } else "Pilih rak, kulkas, atau toko roti untuk mengubah produk."
                            invalidate()
                        }
                        GameMode.STAFF, GameMode.BUSINESS -> Unit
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
            2 -> { mode = GameMode.STOCK; notice = "Ketuk rak untuk mengatur kategori dan harga produk." }
            3 -> { mode = GameMode.STAFF; notice = "Pekerjakan staf sesuai kebutuhan toko." }
            4 -> { mode = GameMode.BUSINESS; notice = "Kelola ekspansi dan perkembangan bisnis." }
        }
        invalidate()
    }

    private fun handleSecondaryButton(x: Float) {
        val labels = when (mode) {
            GameMode.MOVE -> listOf("PUTAR", "JUAL", "SELESAI")
            GameMode.BUILD -> listOf("RAK", "KULKAS", "KASIR", "ROTI", "GUDANG")
            GameMode.STOCK -> listOf("ORDER", "JENIS", "HARGA -", "HARGA +", "SELESAI")
            GameMode.STAFF -> listOf("KASIR", "GUDANG", "BERSIH", "MANAJER", "LATIH")
            GameMode.BUSINESS -> listOf("HARI +", "AREA +", "LANTAI", "PROMO", "CABANG")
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
                0 -> orderStock()
                1 -> changeSelectedCategory()
                2 -> changeSelectedPrice(-10)
                3 -> changeSelectedPrice(10)
                else -> { selectedId = null; mode = GameMode.MOVE }
            }
            GameMode.STAFF -> when (index) {
                0 -> hireStaff(StaffRole.CASHIER)
                1 -> hireStaff(StaffRole.STOCKER)
                2 -> hireStaff(StaffRole.CLEANER)
                3 -> hireStaff(StaffRole.MANAGER)
                else -> trainStaff()
            }
            GameMode.BUSINESS -> when (index) {
                0 -> advanceDay()
                1 -> expandArea()
                2 -> cycleOrAddFloor()
                3 -> runPromotion()
                else -> openBranch()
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
        it.floor == activeFloor && x >= it.x && x < it.x + it.width && y >= it.y && y < it.y + it.height
    }

    private fun canPlace(b: Building, x: Int, y: Int): Boolean {
        if (x < 0 || y < 0 || x + b.width > cols || y + b.height > rows) return false
        return buildings.none { other ->
            other.id != b.id && other.floor == b.floor &&
                x < other.x + other.width && x + b.width > other.x &&
                y < other.y + other.height && y + b.height > other.y
        }
    }

    private fun placeBuilding(type: BuildingType, x: Int, y: Int) {
        val category = defaultCategory(type)
        val initialStock = if (type == BuildingType.SHELF || type == BuildingType.FRIDGE || type == BuildingType.BAKERY) 28 else 0
        val b = Building(nextId, type, x, y, floor = activeFloor, category = category, inventory = initialStock, sellPrice = category.basePrice)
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
        val b = buildings.firstOrNull { it.id == selectedId && it.floor == activeFloor }
        if (b == null || b.type == BuildingType.ENTRANCE || b.type == BuildingType.STAIRS) { notice = "Pilih bangunan yang bisa dijual."; return }
        val refund = b.type.cost / 2
        buildings.remove(b)
        selectedId = null
        cash += refund
        notice = "${b.type.title} dijual. Kamu mendapat Rp $refund."
        saveState()
    }

    private fun orderStock() {
        val cost = 1800
        if (cash < cost) { notice = "Uang tidak cukup untuk memesan stok."; return }
        cash -= cost
        stock += 60
        notice = "Pesanan 60 unit tiba di gudang. Staf gudang akan mengisi rak."
        saveState()
    }

    private fun changeSelectedCategory() {
        val b = buildings.firstOrNull { it.id == selectedId && it.floor == activeFloor }
        if (b == null || !b.sellsProducts) { notice = "Pilih rak, kulkas, atau toko roti dulu."; return }
        val allowed = when (b.type) {
            BuildingType.FRIDGE -> listOf(ProductCategory.DRINKS)
            BuildingType.BAKERY -> listOf(ProductCategory.BAKERY)
            else -> ProductCategory.values().filter { it != ProductCategory.BAKERY }
        }
        val next = (allowed.indexOf(b.category) + 1).coerceAtLeast(0) % allowed.size
        stock += b.inventory
        b.category = allowed[next]
        b.sellPrice = b.category.basePrice
        b.inventory = 0
        notice = "Kategori rak diubah menjadi ${b.category.label}. Isi stok lagi."
        saveState()
    }

    private fun changeSelectedPrice(delta: Int) {
        val b = buildings.firstOrNull { it.id == selectedId && it.floor == activeFloor }
        if (b == null || !b.sellsProducts) { notice = "Pilih rak produk untuk mengubah harga."; return }
        b.sellPrice = (b.sellPrice + delta).coerceIn(40, 1500)
        notice = "Harga ${b.category.label}: Rp ${b.sellPrice}."
        saveState()
    }

    private fun runPromotion() {
        if (cash < 600) { notice = "Uang tidak cukup untuk promosi."; return }
        cash -= 600
        reputation = min(10, reputation + 1)
        notice = "Promosi berhasil! Reputasi naik."
        saveState()
    }

    private fun hireStaff(role: StaffRole) {
        if (employees.size >= 20) { notice = "Jumlah pegawai sudah mencapai batas 20 orang."; return }
        if (cash < role.cost) { notice = "Uang tidak cukup untuk merekrut ${role.label}."; return }
        cash -= role.cost
        employees.add(StaffMember(nextEmployeeId++, role))
        staff = employees.size
        notice = "${role.label} baru bergabung. Tugasnya aktif mulai sekarang."
        saveState()
    }

    private fun trainStaff() {
        if (employees.isEmpty()) { notice = "Belum ada pegawai untuk dilatih."; return }
        if (cash < 900) { notice = "Uang tidak cukup untuk pelatihan."; return }
        cash -= 900
        employees.forEach { it.level = min(5, it.level + 1) }
        notice = "Seluruh pegawai mendapat pelatihan. Produktivitas meningkat."
        saveState()
    }

    private fun advanceDay() {
        val completedDay = day
        val wages = employees.sumOf { it.role.salary * it.level }
        val operating = buildings.count { it.floor == 0 } * 22 + 150
        val branchIncome = branchCount * (350 + storeLevel * 110)
        val managerBonus = employees.filter { it.role == StaffRole.MANAGER }.sumOf { it.level * 120 }
        val profit = branchIncome + managerBonus - wages - operating
        cash += profit
        if (servedToday < max(2, 4 + reputation / 2)) reputation = max(1, reputation - 1)
        else reputation = min(10, reputation + employees.count { it.role == StaffRole.CLEANER }.coerceAtMost(2))
        if (missionProgress >= missionTarget) {
            val reward = 1200 + storeLevel * 350
            cash += reward
            experience += 250
            notice = "Misi selesai! Bonus Rp $reward."
            missionProgress = 0
            missionTarget += 2
        } else notice = "Hari $completedDay: $servedToday pelanggan, omzet Rp $dayRevenue."
        day++
        dayRevenue = 0
        servedToday = 0
        if (stock < 20) notice += " Stok gudang menipis."
        event = randomEvent()
        notice += " Event hari baru: ${event.title}."
        saveState()
    }

    private fun randomEvent(): DailyEvent {
        val choices = listOf(
            DailyEvent("Festival kota", "Pengunjung bertambah karena festival.", 1.35f, 1.05f),
            DailyEvent("Cuaca panas", "Minuman lebih diminati hari ini.", 1.12f, 1.08f),
            DailyEvent("Promo akhir pekan", "Pelanggan datang lebih ramai.", 1.28f, 1.12f),
            DailyEvent("Pasokan terlambat", "Pengisian rak dari gudang melambat.", 0.95f, 1f, true),
            DailyEvent("Hari tenang", "Pengunjung sedikit, cocok menata toko.", 0.82f),
            DailyEvent("Ulasan positif", "Reputasi menarik pelanggan baru.", 1.18f, 1.04f)
        )
        return choices[java.util.Random().nextInt(choices.size)]
    }

    private fun expandArea() {
        val cost = 9000 + expansionLevel * 12000
        if (expansionLevel >= 2) { notice = "Lahan sudah mencapai ukuran maksimum."; return }
        if (cash < cost) { notice = "Perlu Rp $cost untuk memperluas lahan."; return }
        cash -= cost
        expansionLevel++
        notice = "Lahan diperluas menjadi ${cols} x ${rows} petak."
        saveState()
    }

    private fun cycleOrAddFloor() {
        if (floorCount >= 2) {
            activeFloor = (activeFloor + 1) % floorCount
            notice = "Berpindah ke lantai ${activeFloor + 1}."
            return
        }
        val cost = 12000
        if (cash < cost) { notice = "Perlu Rp $cost untuk membangun lantai baru."; return }
        val sx = cols - 1
        val sy = 0
        if (!canPlace(Building(-1, BuildingType.STAIRS, sx, sy, floor = 0), sx, sy)) {
            notice = "Petak tangga di pojok kanan atas terhalang. Kosongkan petaknya dulu."
            return
        }
        cash -= cost
        buildings.add(Building(nextId++, BuildingType.STAIRS, sx, sy, floor = 0))
        buildings.add(Building(nextId++, BuildingType.STAIRS, sx, sy, floor = 1))
        floorCount = 2
        activeFloor = 1
        notice = "Lantai 2 dibangun. Gunakan tombol LANTAI untuk berpindah."
        saveState()
    }

    private fun openBranch() {
        val cost = 22000 + branchCount * 12000
        if (storeLevel < 4) { notice = "Butuh level toko 4 untuk membuka cabang pertama."; return }
        if (cash < cost) { notice = "Perlu Rp $cost untuk membuka cabang."; return }
        cash -= cost
        branchCount++
        notice = "Cabang baru dibuka! Cabang memberi pemasukan setiap hari."
        saveState()
    }

    private fun runPromotion() {
        if (cash < 600) { notice = "Uang tidak cukup untuk promosi."; return }
        cash -= 600
        reputation = min(10, reputation + 1)
        notice = "Promosi berhasil! Reputasi naik."
        saveState()
    }

    private fun totalAvailableStock(): Int = stock + buildings.sumOf { if (it.sellsProducts) it.inventory else 0 }

    private fun eventIndex(): Int = listOf(
        "Hari biasa", "Festival kota", "Cuaca panas", "Promo akhir pekan",
        "Pasokan terlambat", "Hari tenang", "Ulasan positif"
    ).indexOf(event.title).coerceAtLeast(0)

    private fun eventFromIndex(index: Int): DailyEvent = when (index) {
        1 -> DailyEvent("Festival kota", "Pengunjung bertambah karena festival.", 1.35f, 1.05f)
        2 -> DailyEvent("Cuaca panas", "Minuman lebih diminati hari ini.", 1.12f, 1.08f)
        3 -> DailyEvent("Promo akhir pekan", "Pelanggan datang lebih ramai.", 1.28f, 1.12f)
        4 -> DailyEvent("Pasokan terlambat", "Pengisian rak dari gudang melambat.", 0.95f, 1f, true)
        5 -> DailyEvent("Hari tenang", "Pengunjung sedikit, cocok menata toko.", 0.82f)
        6 -> DailyEvent("Ulasan positif", "Reputasi menarik pelanggan baru.", 1.18f, 1.04f)
        else -> DailyEvent("Hari biasa", "Pelanggan datang seperti biasanya.")
    }

    private fun updateSimulation() {
        val now = SystemClock.uptimeMillis()
        if (lastFrameTime == 0L) lastFrameTime = now
        val dt = ((now - lastFrameTime) / 1000f).coerceIn(0f, 0.12f)
        lastFrameTime = now
        spawnTimer += dt
        restockTimer += dt
        val interval = (4.4f - reputation * 0.18f) / event.visitorBonus.coerceAtLeast(0.6f)
        val maxBuyers = (5 + reputation + storeLevel / 2).coerceIn(6, 16)
        if (spawnTimer >= interval && buyers.size < maxBuyers) {
            spawnTimer = 0f
            spawnBuyer()
        }
        buyers.toList().forEach { updateBuyer(it, dt) }
        if (restockTimer >= 2.2f) {
            restockTimer = 0f
            autoRestock()
        }
    }

    private fun spawnBuyer() {
        val floor = if (floorCount > 1 && java.util.Random().nextFloat() < 0.22f) 1 else 0
        val doorType = if (floor == 0) BuildingType.ENTRANCE else BuildingType.STAIRS
        val door = buildings.firstOrNull { it.floor == floor && it.type == doorType } ?: return
        val entries = approachCells(door)
        if (entries.isEmpty()) return
        val start = entries[java.util.Random().nextInt(entries.size)]
        val buyer = Buyer(nextBuyerId, (nextBuyerId * 7) % buyerStyles.size, floor,
            start.first.toFloat(), start.second.toFloat(), BuyerState.WALK_TO_SHELF,
            2500 + java.util.Random().nextInt(8500),
            ProductCategory.values()[java.util.Random().nextInt(ProductCategory.values().size)],
            wantsMore = 1 + java.util.Random().nextInt(3))
        nextBuyerId++
        buyers.add(buyer)
        if (!routeBuyerToShelf(buyer)) startBuyerExit(buyer)
    }

    private fun updateBuyer(buyer: Buyer, dt: Float) {
        when (buyer.state) {
            BuyerState.WALK_TO_SHELF, BuyerState.WALK_TO_CHECKOUT, BuyerState.WALK_TO_EXIT -> {
                moveBuyerAlongPath(buyer, dt)
                if (buyer.pathIndex >= buyer.path.size) when (buyer.state) {
                    BuyerState.WALK_TO_SHELF -> { buyer.state = BuyerState.BROWSING; buyer.timer = 0.65f + (buyer.id % 5) * 0.18f }
                    BuyerState.WALK_TO_CHECKOUT -> { buyer.state = BuyerState.QUEUE; buyer.timer = 0f }
                    BuyerState.WALK_TO_EXIT -> { buyer.timer += dt; if (buyer.timer > 0.6f) buyers.remove(buyer) }
                    else -> Unit
                }
            }
            BuyerState.BROWSING -> {
                buyer.timer -= dt
                if (buyer.timer <= 0f) {
                    val shelf = buildings.firstOrNull { it.id == buyer.targetBuildingId && it.floor == buyer.floor }
                    if (shelf != null && shelf.inventory > 0 && shelf.sellPrice <= buyer.money) {
                        shelf.inventory--
                        buyer.basketItems++
                        buyer.basketValue += shelf.sellPrice
                        buyer.money -= shelf.sellPrice
                    }
                    if (buyer.wantsMore > 0 && buyer.money > 250 &&
                        java.util.Random().nextFloat() < 0.38f && routeBuyerToShelf(buyer)) buyer.wantsMore--
                    else routeBuyerToCheckout(buyer)
                }
            }
            BuyerState.QUEUE -> {
                buyer.patience -= dt
                val rank = buyers.filter { it.floor == buyer.floor && (it.state == BuyerState.QUEUE || it.state == BuyerState.PAYING) }
                    .sortedBy { it.id }.indexOfFirst { it.id == buyer.id }
                if (rank == 0 && employees.any { it.role == StaffRole.CASHIER }) {
                    buyer.state = BuyerState.PAYING
                    val speed = employees.filter { it.role == StaffRole.CASHIER }.sumOf { it.level }.coerceAtLeast(1)
                    buyer.timer = max(0.65f, 2.4f / speed)
                } else if (buyer.patience <= 0f) {
                    unhappyCustomers++
                    reputation = max(1, reputation - 1)
                    startBuyerExit(buyer)
                }
            }
            BuyerState.PAYING -> {
                buyer.timer -= dt
                if (buyer.timer <= 0f) {
                    val earned = (buyer.basketValue * event.revenueBonus).toInt()
                    cash += earned
                    dayRevenue += earned
                    totalRevenue += earned.toLong()
                    totalCustomers++
                    servedToday++
                    missionProgress++
                    if (buyer.basketItems > 0) grantExperience(max(1, earned / 80))
                    if (missionProgress >= missionTarget) notice = "Target misi tercapai! Selesaikan hari untuk menerima hadiah."
                    saveState()
                    startBuyerExit(buyer)
                }
            }
        }
    }

    private fun moveBuyerAlongPath(buyer: Buyer, dt: Float) {
        if (buyer.pathIndex >= buyer.path.size) return
        val target = buyer.path[buyer.pathIndex]
        val dx = target.first - buyer.x
        val dy = target.second - buyer.y
        val distance = kotlin.math.sqrt(dx * dx + dy * dy)
        val step = dt * 2.15f
        if (distance <= step || distance < 0.02f) {
            buyer.x = target.first.toFloat()
            buyer.y = target.second.toFloat()
            buyer.facingRight = dx >= 0
            buyer.pathIndex++
        } else {
            buyer.x += dx / distance * step
            buyer.y += dy / distance * step
            if (kotlin.math.abs(dx) > 0.01f) buyer.facingRight = dx > 0
        }
    }

    private fun routeBuyerToShelf(buyer: Buyer): Boolean {
        val shelves = buildings.filter {
            it.floor == buyer.floor && it.sellsProducts && it.inventory > 0 &&
                it.id !in buyer.visitedShelves && it.sellPrice <= buyer.money
        }.sortedBy { if (it.category == buyer.preferredCategory) 0 else 1 }
        for (shelf in shelves) {
            if (routeBuyerToBuilding(buyer, shelf)) {
                buyer.targetBuildingId = shelf.id
                buyer.visitedShelves.add(shelf.id)
                buyer.state = BuyerState.WALK_TO_SHELF
                return true
            }
        }
        return false
    }

    private fun routeBuyerToCheckout(buyer: Buyer) {
        for (checkout in buildings.filter { it.floor == buyer.floor && it.type == BuildingType.CHECKOUT }) {
            if (routeBuyerToBuilding(buyer, checkout)) {
                buyer.targetBuildingId = checkout.id
                buyer.state = BuyerState.WALK_TO_CHECKOUT
                return
            }
        }
        if (buyer.basketItems > 0) unhappyCustomers++
        startBuyerExit(buyer)
    }

    private fun routeBuyerToBuilding(buyer: Buyer, building: Building): Boolean {
        val sx = buyer.x.toInt().coerceIn(0, cols - 1)
        val sy = buyer.y.toInt().coerceIn(0, rows - 1)
        val options = approachCells(building).mapNotNull { target ->
            val path = findPath(sx, sy, target.first, target.second, buyer.floor) ?: return@mapNotNull null
            target to path
        }.sortedBy { it.second.size }
        val best = options.firstOrNull() ?: return false
        buyer.path = best.second
        buyer.pathIndex = 0
        return true
    }

    private fun startBuyerExit(buyer: Buyer) {
        val doorType = if (buyer.floor == 0) BuildingType.ENTRANCE else BuildingType.STAIRS
        val door = buildings.firstOrNull { it.floor == buyer.floor && it.type == doorType }
        if (door == null || !routeBuyerToBuilding(buyer, door)) buyers.remove(buyer)
        else { buyer.state = BuyerState.WALK_TO_EXIT; buyer.timer = 0f }
    }

    private fun approachCells(building: Building): List<Pair<Int, Int>> {
        return listOf(
            building.x - 1 to building.y, building.x + building.width to building.y,
            building.x to building.y - 1, building.x to building.y + building.height
        ).filter { isWalkable(it.first, it.second, building.floor) }
    }

    private fun isWalkable(x: Int, y: Int, floor: Int): Boolean {
        if (x !in 0 until cols || y !in 0 until rows) return false
        return buildings.none { b ->
            b.floor == floor && x >= b.x && x < b.x + b.width && y >= b.y && y < b.y + b.height
        }
    }

    private fun findPath(sx: Int, sy: Int, tx: Int, ty: Int, floor: Int): List<Pair<Int, Int>>? {
        if (sx == tx && sy == ty) return emptyList()
        if (!isWalkable(tx, ty, floor)) return null
        val total = cols * rows
        val start = sy * cols + sx
        val target = ty * cols + tx
        val previous = IntArray(total) { -1 }
        val queue = java.util.ArrayDeque<Int>()
        previous[start] = start
        queue.add(start)
        val dirs = arrayOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            if (current == target) break
            val x = current % cols
            val y = current / cols
            for ((dx, dy) in dirs) {
                val nx = x + dx
                val ny = y + dy
                if (nx !in 0 until cols || ny !in 0 until rows || !isWalkable(nx, ny, floor)) continue
                val next = ny * cols + nx
                if (previous[next] != -1) continue
                previous[next] = current
                queue.add(next)
            }
        }
        if (previous[target] == -1) return null
        val path = mutableListOf<Pair<Int, Int>>()
        var cursor = target
        while (cursor != start) {
            path.add(cursor % cols to cursor / cols)
            cursor = previous[cursor]
        }
        path.reverse()
        return path
    }

    private fun autoRestock() {
        val workerLevel = employees.filter { it.role == StaffRole.STOCKER }.sumOf { it.level }
        if (workerLevel <= 0 || stock <= 0 || event.stockerPenalty) return
        val shelf = buildings.filter { it.sellsProducts && it.inventory < 35 }.minByOrNull { it.inventory } ?: return
        val quantity = min(stock, min(2 + workerLevel * 2, 35 - shelf.inventory))
        shelf.inventory += quantity
        stock -= quantity
        saveState()
    }

    private fun grantExperience(amount: Int) {
        experience += amount
        while (experience >= storeLevel * 300) {
            experience -= storeLevel * 300
            storeLevel++
            cash += 1000 + storeLevel * 250
            notice = "Supermarket naik ke level $storeLevel! Bonus uang diterima."
        }
    }

    private fun compactNumber(value: Int): String = when {
        value >= 1_000_000 -> String.format(Locale.US, "%.1f jt", value / 1_000_000f)
        value >= 10_000 -> String.format(Locale.US, "%.1f rb", value / 1_000f)
        else -> "Rp $value"
    }

    private fun saveState() {
        val packed = buildings.joinToString(";") {
            listOf(it.id, it.type.name, it.x, it.y, it.rotation, it.floor, it.category.name, it.inventory, it.sellPrice).joinToString(",")
        }
        val packedEmployees = employees.joinToString(";") { "${it.id},${it.role.name},${it.level}" }
        prefs.edit().putInt("cash", cash).putInt("stock", stock).putInt("day", day)
            .putInt("reputation", reputation).putInt("staff", employees.size).putInt("next_id", nextId)
            .putString("buildings", packed).putInt("expansion", expansionLevel)
            .putInt("floor_count", floorCount).putInt("active_floor", activeFloor)
            .putInt("next_buyer_id", nextBuyerId).putInt("next_employee_id", nextEmployeeId)
            .putInt("day_revenue", dayRevenue).putLong("total_revenue", totalRevenue)
            .putInt("total_customers", totalCustomers).putInt("served_today", servedToday)
            .putInt("store_level", storeLevel).putInt("experience", experience)
            .putInt("mission_progress", missionProgress).putInt("mission_target", missionTarget)
            .putInt("branch_count", branchCount).putInt("event_index", eventIndex())
            .putString("employees", packedEmployees).apply()
    }

    private fun loadState() {
        cash = prefs.getInt("cash", 15000)
        stock = prefs.getInt("stock", 180)
        day = prefs.getInt("day", 1)
        reputation = prefs.getInt("reputation", 3)
        staff = prefs.getInt("staff", 2)
        nextId = prefs.getInt("next_id", 1)
        expansionLevel = prefs.getInt("expansion", 0).coerceIn(0, 2)
        floorCount = prefs.getInt("floor_count", 1).coerceIn(1, 2)
        activeFloor = prefs.getInt("active_floor", 0).coerceIn(0, floorCount - 1)
        nextBuyerId = prefs.getInt("next_buyer_id", 1)
        nextEmployeeId = prefs.getInt("next_employee_id", 1)
        dayRevenue = prefs.getInt("day_revenue", 0)
        totalRevenue = prefs.getLong("total_revenue", 0L)
        totalCustomers = prefs.getInt("total_customers", 0)
        servedToday = prefs.getInt("served_today", 0)
        storeLevel = prefs.getInt("store_level", 1)
        experience = prefs.getInt("experience", 0)
        missionProgress = prefs.getInt("mission_progress", 0)
        missionTarget = prefs.getInt("mission_target", 5)
        branchCount = prefs.getInt("branch_count", 0)
        val packed = prefs.getString("buildings", null)
        if (packed.isNullOrBlank()) createStarterStore() else {
            packed.split(";").forEach { item ->
                val parts = item.split(",")
                try {
                    if (parts.size >= 5) {
                        val type = BuildingType.valueOf(parts[1])
                        val floor = if (parts.size >= 6) parts[5].toInt() else 0
                        val category = if (parts.size >= 7) ProductCategory.valueOf(parts[6]) else defaultCategory(type)
                        val inventory = if (parts.size >= 8) parts[7].toInt() else if (type == BuildingType.SHELF || type == BuildingType.FRIDGE || type == BuildingType.BAKERY) 25 else 0
                        val price = if (parts.size >= 9) parts[8].toInt() else category.basePrice
                        val b = Building(parts[0].toInt(), type, parts[2].toInt(), parts[3].toInt(), parts[4].toInt(),
                            floor, category, inventory, price)
                        if (floor in 0 until floorCount && canPlace(b, b.x, b.y)) buildings.add(b)
                    }
                } catch (_: IllegalArgumentException) { }
            }
            if (buildings.isEmpty()) createStarterStore()
        }
        employees.clear()
        val packedEmployees = prefs.getString("employees", null)
        if (!packedEmployees.isNullOrBlank()) {
            packedEmployees.split(";").forEach { item ->
                val parts = item.split(",")
                if (parts.size == 3) try {
                    employees.add(StaffMember(parts[0].toInt(), StaffRole.valueOf(parts[1]), parts[2].toInt().coerceIn(1, 5)))
                } catch (_: IllegalArgumentException) { }
            }
        }
        if (employees.isEmpty()) {
            employees.add(StaffMember(nextEmployeeId++, StaffRole.CASHIER))
            employees.add(StaffMember(nextEmployeeId++, StaffRole.STOCKER))
            repeat((staff - 2).coerceAtLeast(0).coerceAtMost(8)) { employees.add(StaffMember(nextEmployeeId++, StaffRole.CLEANER)) }
        }
        staff = employees.size
        nextId = max(nextId, (buildings.maxOfOrNull { it.id } ?: 0) + 1)
        nextEmployeeId = max(nextEmployeeId, (employees.maxOfOrNull { it.id } ?: 0) + 1)
        event = eventFromIndex(prefs.getInt("event_index", 0))
    }

    private fun createStarterStore() {
        buildings.clear()
        buildings.add(Building(nextId++, BuildingType.STORAGE, 0, 0))
        buildings.add(Building(nextId++, BuildingType.SHELF, 2, 2, category = ProductCategory.GROCERY, inventory = 42))
        buildings.add(Building(nextId++, BuildingType.SHELF, 5, 2, category = ProductCategory.PRODUCE, inventory = 36))
        buildings.add(Building(nextId++, BuildingType.FRIDGE, 0, 5, category = ProductCategory.DRINKS, inventory = 40))
        buildings.add(Building(nextId++, BuildingType.BAKERY, 5, 5, category = ProductCategory.BAKERY, inventory = 35))
        buildings.add(Building(nextId++, BuildingType.CHECKOUT, 3, 7))
        buildings.add(Building(nextId++, BuildingType.ENTRANCE, 7, 8))
    }
}
