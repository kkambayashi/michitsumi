package io.github.kkambayashi.michitsumi.core

import io.github.kkambayashi.michitsumi.core.physics.Grip
import io.github.kkambayashi.michitsumi.core.geo.ConversionParams
import io.github.kkambayashi.michitsumi.core.model.AppJson
import io.github.kkambayashi.michitsumi.core.model.Placement
import io.github.kkambayashi.michitsumi.core.physics.PartBodyFactory
import io.github.kkambayashi.michitsumi.core.physics.PartSize
import io.github.kkambayashi.michitsumi.core.physics.PartGeometry
import io.github.kkambayashi.michitsumi.core.physics.StackWorld
import io.github.kkambayashi.michitsumi.core.sample.SampleParts
import io.github.kkambayashi.michitsumi.core.svg.TowerSvg
import io.github.kkambayashi.michitsumi.core.weather.Sky
import io.github.kkambayashi.michitsumi.core.model.Tower
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Test
import kotlin.test.assertFailsWith

class StackWorldTest {
    /** テストで作った物理ワールドを閉じる（閉じ忘れても、次のテストに持ち越さない） */
    @After fun closeWorlds() = StackWorld.closeAllForTest()

    @Test
    fun `閉じたワールドは使えず、開いている数から外れる`() {
        val before = StackWorld.openCount
        val world = StackWorld()
        val piece = world.place(SampleParts.all.first(), x = 0.0, y = 1.0, angle = 0.0)
        assertEquals(before + 1, StackWorld.openCount)

        world.close()
        assertTrue(world.isClosed)
        assertEquals(before, StackWorld.openCount)
        world.close() // 2 回目は何もしない
        assertEquals(before, StackWorld.openCount)

        // 閉じたあとに使ったら、すぐ止める（エンジンを替えたあとは、閉じたワールドに触ると落ちるので）
        assertFailsWith<IllegalStateException> { world.step(1.0 / 60) }
        assertFailsWith<IllegalStateException> { world.height() }
        assertFailsWith<IllegalStateException> { world.renderShapes() }
        assertFailsWith<IllegalStateException> { piece.centerY }
    }

    private fun settle(world: StackWorld, maxSeconds: Double = 10.0): Double {
        var t = 0.0
        while (t < maxSeconds) {
            world.step(1.0 / 60.0)
            t += 1.0 / 60.0
            if (t > 1.0 && world.isSettled()) break
        }
        return t
    }

    @Test
    fun `part body has one fixture per segment plus one per corner`() {
        val world = StackWorld()
        val bar = SampleParts.byId("sample-bar")!!
        val piece = world.place(bar, x = 0.0, y = 2.0, angle = 0.0)
        // 棒：線分 1 本だけ（両端は四角く切った長方形。継ぎ目は無い）
        assertEquals(bar.points.size - 1, piece.shapeCount)
        assertTrue(world.massForTest(piece) > 0)
        // L 字：線分 2 本＋曲がり角の継ぎ目 1 つ
        val l = SampleParts.byId("sample-l")!!
        assertEquals(3, l.points.size)
        assertEquals(3, world.place(l, x = 0.0, y = 4.0, angle = 0.0).shapeCount)
    }

    @Test
    fun `a bar dropped flat on the platform settles and has height`() {
        val world = StackWorld()
        val bar = SampleParts.byId("sample-bar")!!
        // 棒は縦長（北向き）なので 90° 回して横に寝かせる
        world.place(bar, x = 0.0, y = 1.0, angle = Math.PI / 2)
        val t = settle(world)
        assertTrue("should settle within 10 s (took $t)", world.isSettled())
        assertTrue(world.removeFallen().isEmpty())
        val h = world.height()
        assertTrue("height should be about the thickness, was $h", h in 0.10..0.30)
    }

    @Test
    fun `a part dropped far off the platform falls and is removed`() {
        val world = StackWorld()
        val l = SampleParts.byId("sample-l")!!
        val piece = world.place(l, x = 3.0, y = 1.0, angle = 0.0)
        settle(world, maxSeconds = 6.0)
        val fallen = world.removeFallen()
        assertEquals(1, fallen.size)
        assertEquals(0.0, world.height(), 1e-9)
        // 外したパーツのボディは消してあるので、触ったらすぐ止める（そのまま読むと、C のメモリを読み違える）
        assertFailsWith<IllegalStateException> { piece.centerY }
        assertFailsWith<IllegalStateException> { piece.push(0.0, 1.0) }
    }

    @Test
    fun `stacking several parts increases height`() {
        val world = StackWorld()
        var y = 1.0
        for (part in listOf("sample-bar", "sample-l", "sample-u").map { SampleParts.byId(it)!! }) {
            // 棒は寝かせて土台にする。立てると幅 15 cm の端だけで立つので、上に載せた形しだいで倒れ、
            // 結果が物理エンジンの細かい違いで変わる（Box2D では、平らに着地した棒が数度揺れる。決定 96）
            val angle = if (part.id == "sample-bar") Math.PI / 2 else 0.0
            world.place(part, x = 0.0, y = y, angle = angle)
            settle(world)
            world.removeFallen()
            y = world.height() + 1.0
        }
        assertTrue("some parts should remain", world.placedParts.isNotEmpty())
        assertTrue("height ${world.height()}", world.height() > 0.3)
        assertEquals(world.placedParts.size, world.placements().size)

        // SVG も壊れていないこと
        val tower = Tower(parts = world.placedParts, placements = world.placements(), height = world.height().toFloat(), createdAt = 0L)
        val svg = TowerSvg.render(tower)
        assertTrue(svg.startsWith("<svg"))
        assertTrue(svg.endsWith("</svg>"))
    }

    @Test
    fun `placed parts are drawn round while their bodies stay angular`() {
        val world = StackWorld()
        val l = SampleParts.all.first { it.points.size >= 3 }
        val piece = world.place(l, x = 0.0, y = 2.0, angle = 0.3)
        // 当たり判定は角ばった形（fixture）、描くのは丸い見た目の形
        assertEquals(PartGeometry.collisionShapes(l).size, piece.shapeCount)
        val shapes = world.renderShapes()
        assertEquals(1 + PartGeometry.shapes(l).size, shapes.size) // 台＋見た目の多角形
        // 見た目の多角形は、置いた位置のまわりにある（ボディの位置・向きに動かしてある）
        val drawn = shapes.drop(1).filterIsInstance<StackWorld.RenderShape.Poly>()
        assertTrue(drawn.all { poly -> poly.ys.all { it > 1.0 && it < 3.0 } })
    }

    @Test
    fun `rainy and snowy parts are slippery`() {
        assertEquals(Grip.NORMAL, Grip.of(null))
        assertEquals(Grip.NORMAL, Grip.of(Sky.CLEAR))
        assertEquals(Grip.CLOUDY, Grip.of(Sky.CLOUDY))
        // 画面に出す天気は 4 つ（決定 73）：霧はくもり、霧雨と雷雨は雨と同じ滑り方
        assertEquals(Grip.CLOUDY, Grip.of(Sky.FOG))
        assertEquals(Grip.WET, Grip.of(Sky.DRIZZLE))
        assertEquals(Grip.WET, Grip.of(Sky.RAIN))
        assertEquals(Grip.WET, Grip.of(Sky.THUNDER))
        assertEquals(Grip.ICY, Grip.of(Sky.SNOW))
        // 晴れ → くもり → 雨 → 雪 の順に滑りやすい（摩擦が小さい）。晴れは前と同じ値
        val order = listOf(Grip.NORMAL, Grip.CLOUDY, Grip.WET, Grip.ICY)
        assertEquals(order, Grip.entries.toList())
        assertTrue(order.zipWithNext().all { (a, b) -> a.friction > b.friction })
        assertEquals(PartBodyFactory.DEFAULT_MATERIAL.friction, Grip.NORMAL.friction, 0.0)
        // 一言を出すのは、はっきり滑る雨・雪だけ
        assertEquals(listOf(Grip.WET, Grip.ICY), order.filter { it.label != null })

        // 止まった棒を、横に同じ速さで押す。
        // 晴れの棒の上に乗せた棒なら、雪の日の棒のほうが遠くまで滑る。台の上に直接置いた棒なら、雪の日でも晴れと同じ（台は滑らない）
        fun slide(grip: Grip, onBar: Boolean): Double {
            val world = StackWorld()
            val bar = SampleParts.byId("sample-bar")!!
            if (onBar) {
                world.place(bar, x = 0.0, y = 0.3, angle = Math.PI / 2)
                settle(world)
            }
            val piece = world.place(bar, x = -0.2, y = world.height() + 0.3, angle = Math.PI / 2, grip = grip)
            // Box2D は摩擦を Float で持つので、Double の値とは 1e-6 の違いまで同じとみなす
            assertTrue(piece.frictions.all { kotlin.math.abs(it - grip.friction) < 1e-6 })
            settle(world)
            val start = piece.centerX
            piece.push(1.5, 0.0) // 止まったパーツも起こして押す
            repeat(120) { world.step(1.0 / 60.0) }
            return piece.centerX - start
        }
        val normalOnBar = slide(Grip.NORMAL, onBar = true)
        val icyOnBar = slide(Grip.ICY, onBar = true)
        assertTrue("on a bar: normal $normalOnBar, icy $icyOnBar", icyOnBar > normalOnBar * 1.5)
        val normalOnPlatform = slide(Grip.NORMAL, onBar = false)
        val icyOnPlatform = slide(Grip.ICY, onBar = false)
        assertEquals("on the platform", normalOnPlatform, icyOnPlatform, 0.01)
    }

    @Test
    fun `slippery parts slip on each other but never on the platform`() {
        // パーツどうし：晴れどうしは前と同じ（掛けて平方根）、滑りやすい面があれば滑りやすい方（乗せても、乗せられても滑る）
        val mixing = StackWorld()
        assertEquals(0.7, mixing.mixFrictionForTest(Grip.NORMAL.friction, Grip.NORMAL.friction), 1e-9)
        assertEquals(Grip.WET.friction, mixing.mixFrictionForTest(Grip.NORMAL.friction, Grip.WET.friction), 1e-9)
        assertEquals(Grip.ICY.friction, mixing.mixFrictionForTest(Grip.ICY.friction, Grip.NORMAL.friction), 1e-9)
        assertEquals(Grip.ICY.friction, mixing.mixFrictionForTest(Grip.WET.friction, Grip.ICY.friction), 1e-9)
        // Box2D から来る晴れの値（Float の 0.7f。Double にすると 0.69999…）も晴れとして扱い、滑りやすい方を取る枝に入れない
        assertEquals(kotlin.math.sqrt(0.7 * 0.8), mixing.mixFrictionForTest(Grip.NORMAL.friction.toFloat().toDouble(), 0.8), 1e-6)

        // 台との間：台の印で見分けて、どの天気のパーツでも晴れと同じ値にする（台は滑らない）。
        // 触れている形の摩擦と印から求めた値で確かめる（Box2D は接触の摩擦を見せない。実際に効いているかは、滑る距離のテストで見る）
        val sunnyOnPlatform = kotlin.math.sqrt(Grip.NORMAL.friction * StackWorld.PLATFORM_FRICTION)
        assertEquals(sunnyOnPlatform, StackWorld.PLATFORM_CONTACT_FRICTION, 1e-9)
        for (grip in Grip.entries) {
            val world = StackWorld()
            val piece = world.place(SampleParts.byId("sample-bar")!!, x = 0.0, y = 0.3, angle = Math.PI / 2, grip = grip)
            settle(world)
            val frictions = world.contactFrictionsForTest(piece)
            assertTrue("${grip.name} touches the platform", frictions.isNotEmpty())
            frictions.forEach { assertEquals(grip.name, sunnyOnPlatform, it, 1e-9) }
        }
    }

    @Test
    fun `ほかのワールドを閉じても、摩擦の決め方は変わらない`() {
        // Boks2d 0.1.1 は摩擦のコールバックを、ワールドごとではなくスレッドに 1 つだけ持つ（最後に登録したもの）。
        // それを登録したワールドを閉じると外れ、残ったワールドの摩擦が掛け算になる（雪の棒は台から滑り落ちる）。
        // アプリでは、90 秒チャレンジから戻ると、チャレンジのワールドが閉じて、毎日や通常のワールドが残る
        fun slideOnPlatform(closeAnother: Boolean): Double {
            val world = StackWorld()
            val piece = world.place(SampleParts.byId("sample-bar")!!, x = -0.2, y = 0.3, angle = Math.PI / 2, grip = Grip.ICY)
            settle(world)
            if (closeAnother) StackWorld().close()
            val start = piece.centerX
            piece.push(1.5, 0.0)
            repeat(120) { world.step(1.0 / 60.0) }
            return piece.centerX - start
        }
        assertEquals(slideOnPlatform(closeAnother = false), slideOnPlatform(closeAnother = true), 0.01)
    }

    @Test
    fun `the samples show the size difference from short to long walks`() {
        // 見本には、短い道（となりの角まで・165 m）と長い道（土手をずっと歩く・1,631 m）があり、積むと大きさの差が見える（#71 の C のレビュー）
        val sizes = SampleParts.all.associate { it.id to PartSize.of(it.distanceM) }
        assertTrue("shortest ${sizes.values.min()}", sizes.values.min() <= 0.75)
        assertTrue("longest ${sizes.values.max()}", sizes.values.max() >= 1.3)
    }

    @Test
    fun `longer walks make bigger parts`() {
        assertEquals(PartSize.MIN, PartSize.of(0), 1e-9)
        // パーツになる最短の道（150 m）で、いちばん小さい 0.7 倍になる（前は 100 m にしていて、0.8 倍より小さくならなかった）
        assertEquals(ConversionParams.DEFAULT.minDistanceM, PartSize.SHORT_M, 0.0)
        assertEquals(PartSize.MIN, PartSize.of(150), 1e-9)
        assertEquals(PartSize.MAX, PartSize.of(2000), 1e-9)
        assertEquals(PartSize.MAX, PartSize.of(50_000), 1e-9)
        // 450 m ほどでちょうど 1 倍。長いほど大きい
        assertEquals(1.0, PartSize.of(450), 0.02)
        val sizes = listOf(150, 200, 450, 800, 1600, 2000).map { PartSize.of(it) }
        assertTrue(sizes.zipWithNext().all { (a, b) -> a < b })
    }

    @Test
    fun `a bigger part is bigger in the world and its size is saved in the placement`() {
        // 寝かせた棒の高さは太さ×大きさ。大きさ 1.4 は 0.7 の 2 倍の高さになる
        fun lay(scale: Double): Pair<Double, Placement> {
            val world = StackWorld()
            world.place(SampleParts.byId("sample-bar")!!, x = 0.0, y = 0.3, angle = Math.PI / 2, scale = scale)
            settle(world)
            return world.height() to world.placements().single()
        }
        val (small, smallPlacement) = lay(0.7)
        val (big, bigPlacement) = lay(1.4)
        assertEquals(0.7f, smallPlacement.scale, 1e-6f)
        assertEquals(1.4f, bigPlacement.scale, 1e-6f)
        assertEquals("small $small, big $big", 2.0, big / small, 0.1)
    }

    @Test
    fun `towers saved before sizes existed read as size 1`() {
        val old = """{"partId":"a","x":0.0,"y":0.1,"angleRad":0.0}"""
        assertEquals(1f, AppJson.decodeFromString(Placement.serializer(), old).scale)
        // 新しいタワーは大きさも書き出す
        assertTrue("\"scale\":1.4" in AppJson.encodeToString(Placement.serializer(), Placement("a", 0f, 0f, 0f, scale = 1.4f)))
    }

    @Test
    fun `render shapes include the platform`() {
        val world = StackWorld()
        val shapes = world.renderShapes()
        assertEquals(1, shapes.size)
        assertTrue(shapes.first() is StackWorld.RenderShape.Poly)
    }

    @Test
    fun `描く図形のボディの番号：台は 0、置いたパーツは同じパーツでも 1 つずつ違い、落ちたあとも使い回さない`() {
        val world = StackWorld()
        val bar = SampleParts.all.first { it.kind.name == "BAR" }
        world.place(bar, 0.0, 0.5, 0.0)
        world.place(bar, 0.0, 1.0, 0.0)
        val first = world.renderShapes()
        assertTrue("台", first.first().body == StackWorld.PLATFORM_BODY_ID)
        val ids = first.drop(1).map { it.body }.distinct()
        assertEquals("同じパーツを 2 つ置いたら 2 つの積み木", 2, ids.size)
        assertTrue("置いたパーツは台と別の番号", StackWorld.PLATFORM_BODY_ID !in ids)
        // 台の外へ落として外し、もう一度置く
        world.place(bar, 10.0, -50.0, 0.0)
        val third = world.renderShapes().drop(1).map { it.body }.distinct() - ids.toSet()
        assertEquals(1, third.size)
        world.removeFallen()
        world.place(bar, 0.0, 2.0, 0.0)
        val now = world.renderShapes().drop(1).map { it.body }.distinct()
        assertEquals(3, now.size)
        assertTrue("外したパーツの番号は使い回さない", third.single() !in now)
    }

    @Test
    fun `重なりの問い合わせ：台や置いたパーツに重なるかだけを答え、ワールドは変えない`() {
        val world = StackWorld()
        val bar = SampleParts.all.first { it.kind.name == "BAR" }
        assertTrue("台にめり込む高さ", world.overlaps(bar, 0.0, 0.0, 0.0))
        assertTrue("台の上に浮いている", !world.overlaps(bar, 0.0, 1.0, 0.0))
        assertTrue("台の外の横", !world.overlaps(bar, 3.0, 0.0, 0.0))
        world.place(bar, 0.0, 0.5, 0.0)
        assertTrue("置いたパーツと同じ所", world.overlaps(bar, 0.0, 0.5, 0.0))
        assertTrue("置いたパーツよりずっと上", !world.overlaps(bar, 0.0, 3.0, 0.0))
        assertEquals("問い合わせではパーツは増えない", 1, world.placedParts.size)
    }

    /**
     * 着地したときに、回りながら跳ねすぎない（#110・決定 63）。見本のパーツを、いろいろな向きで台の上 1.5 m から落とし、
     * 着いてから重心が跳ね上がった高さを測る。回転の減衰が 0.3 のときは、平均 3.6 cm・いちばん大きいときで 16 cm だった
     */
    @Test
    fun `着地で回りながら跳ねすぎない`() {
        var sum = 0.0
        var most = 0.0
        var n = 0
        for (part in SampleParts.all) for (angle in listOf(0.0, 30.0, 75.0, 120.0)) {
            val world = StackWorld()
            val piece = world.place(part, 0.0, 1.5, Math.toRadians(angle), PartSize.of(part.distanceM))
            var touched = false
            var lowest = Double.MAX_VALUE
            var rebound = 0.0
            var t = 0.0
            while (t < 4.0) {
                world.step(1.0 / 60)
                t += 1.0 / 60
                // 落ちる速さが落ちたら、着いたことにする
                if (!touched && t > 0.2 && piece.velocityY > -0.5) touched = true
                if (touched) {
                    lowest = minOf(lowest, piece.centerY)
                    rebound = maxOf(rebound, piece.centerY - lowest)
                }
            }
            sum += rebound
            most = maxOf(most, rebound)
            n++
        }
        assertTrue("跳ね上がりの平均（${sum / n} m）", sum / n < 0.03)
        assertTrue("いちばん大きい跳ね上がり（$most m）", most < 0.12)
    }

    @Test
    fun `共有ページの絵の台は、タワーが持つ台の幅で描く（前のタワーは今までの台の幅。決定 66）`() {
        val part = SampleParts.all.first()
        val narrow = Tower(parts = listOf(part), placements = listOf(io.github.kkambayashi.michitsumi.core.model.Placement(part.id, 0f, 0.1f, 0f)), height = 0.2f, createdAt = 0L)
        assertEquals(StackWorld.PLATFORM_WIDTH.toFloat(), narrow.platformWidth)
        val wide = narrow.copy(platformWidth = 2.8f)
        // 台の四角（#4A4E69）の幅を、同じ縮尺で描いたときに比べる（縮尺を合わせるため、パーツを左右の端に置いて範囲をそろえる）
        fun platformRectWidth(t: Tower): Double {
            val spread = t.copy(placements = t.placements + listOf(
                io.github.kkambayashi.michitsumi.core.model.Placement(part.id, -3f, 0.1f, 0f),
                io.github.kkambayashi.michitsumi.core.model.Placement(part.id, 3f, 0.1f, 0f),
            ))
            val rect = Regex("""<rect [^>]*width="([0-9.]+)"[^>]*fill="#4A4E69"""").find(TowerSvg.render(spread))!!
            return rect.groupValues[1].toDouble()
        }
        assertEquals(2.0, platformRectWidth(wide) / platformRectWidth(narrow), 0.01)
    }

    @Test
    fun `固めたパーツは、上から落ちてきたパーツが当たっても動かない（決定 70）`() {
        val bar = SampleParts.byId("sample-bar")!!
        val world = StackWorld()
        // 台の端に半分はみ出した棒（固めないと、上から落ちてきた棒に押されて傾き、落ちる置き方）
        val base = world.place(bar, x = 0.7, y = 0.06, angle = 0.0)
        world.freeze(base)
        val before = world.placements().single()
        assertTrue("固めたパーツは、止まったかを見ない", world.isSettled())
        val dropped = SampleParts.byId("sample-l")!!
        world.place(dropped, x = 1.0, y = 1.5, angle = 0.3)
        settle(world)
        world.removeFallen()
        val after = world.placements().first { it.partId == bar.id }
        assertEquals(before.x, after.x, 1e-6f)
        assertEquals(before.y, after.y, 1e-6f)
        assertEquals(before.angleRad, after.angleRad, 1e-6f)
        assertEquals(0, world.movingCount())
    }
}
