package com.shilapi.xcertplay

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.graphics.SurfaceTexture
import android.os.*
import android.view.Surface
import com.shilapi.xcertplay.airplay.AirPlayContact
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

/** 小零桌面的地图位：区域怎么取、不用开共享开关、触摸送得到、走了会撤。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28])
@LooperMode(LooperMode.Mode.PAUSED)
class DeskScreenTest {
    @Test fun slotsBecomeAreasOfTheSameShape() {
        assertEquals(listOf(700 to 526, 924 to 526), DeskScreen.parse("700x526,924x526,1x1,坏的"))
        val areas = CarPlayViewAreas.build(1024, 536,
            listOf(CarPlayViewAreas.Screen(1024, 536, portrait = false)), CarPlayDock.AUTOMATIC,
            splitWindow = { null }, startPortrait = false, deskSlots = listOf(700 to 526, 924 to 526))!!
        assertEquals(CarPlayViewAreas.Kind.FULL_SCREEN, areas.kindOf(areas.current))
        val small = areas.desk(700, 526)!!
        val large = areas.desk(924, 526)!!
        assertNotEquals(small, large)
        assertEquals(700.0 / 526, areas.areas[small].width.toDouble() / areas.areas[small].height, .01)
        assertEquals(924.0 / 526, areas.areas[large].width.toDouble() / areas.areas[large].height, .01)
        assertTrue(areas.areas.all { it.width <= 1024 && it.height <= 536 })
        areas.use(small)
        assertEquals(CarPlayViewAreas.Kind.FULL_SCREEN, areas.kindOf(areas.fullScreen()!!))
        // 桌面在看时，窗口变化仍然回到整屏，不会把地图位当成分屏。
        assertEquals(areas.fullScreen(), areas.indexFor(1024, 536, splitScreen = false))
    }

    @Test fun firstConnectionAlreadyKnowsTheSlotWhenTheDeskIsHome() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val packages = shadowOf(context.packageManager)
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        assertTrue("别的桌面不多声明", DeskScreen.slots(context).isEmpty())
        packages.addResolveInfoForIntent(home, android.content.pm.ResolveInfo().apply {
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = "com.iflytek.cutefly.speechclient"; name = "local.t03.xiaoling.DeskActivity"
            }
        })
        assertEquals(listOf(700 to 526, 924 to 526), DeskScreen.slots(context))
        // 桌面报过真实大小后用真实的。
        DeskScreen.saveSlots(context, "743x640,967x640")
        assertEquals(listOf(743 to 640, 967 to 640), DeskScreen.slots(context))
    }

    @Test fun xiaolingGetsTheMainScreenAndSendsTouches() {
        val controller = Robolectric.buildService(MapSurfaceService::class.java).create()
        val service = controller.get()
        shadowOf(service.packageManager).installPackage(PackageInfo().apply {
            packageName = "local.t03.xiaoling"
            applicationInfo = ApplicationInfo().apply { uid = Process.myUid(); packageName = "local.t03.xiaoling" }
        })
        val outputs = linkedMapOf<String, Surface>()
        MapMirrors.sink = { key, surface -> if (surface == null) outputs.remove(key) else outputs[key] = surface }
        val touched = mutableListOf<List<AirPlayContact>>()
        var placed = 0
        DeskScreen.host = object : DeskScreen.Host {
            override val streaming = true
            override fun picture() = DeskScreen.Picture(1024, 536, 0, 0, 712, 536, true)
            override fun touch(contacts: List<AirPlayContact>) = touched.add(contacts)
            override fun place() { placed++ }
        }
        val replies = mutableListOf<Message>()
        val client = Messenger(Handler(Looper.getMainLooper()) { replies += Message.obtain(it); true })
        val endpoint = Messenger(service.onBind(Intent(MapSurfaceEndpoint.ACTION)))
        fun send(what: Int, fill: Bundle.() -> Unit) {
            endpoint.send(Message.obtain(null, what).apply { replyTo = client; data = Bundle().apply(fill) })
            shadowOf(Looper.getMainLooper()).idle()
        }
        try {
            AirPlayPersistence.saveLauncherMapSharing(service, false)
            send(MapSurfaceEndpoint.ATTACH) {
                putInt("version", 1); putString("screen", "main"); putParcelable("surface", Surface(SurfaceTexture(0)))
                putInt("w", 700); putInt("h", 526); putString("slots", "700x526,924x526")
            }
            assertEquals(MapSurfaceEndpoint.ATTACHED, replies.last().what)
            assertTrue(DeskScreen.isDesk(outputs.keys.single()))
            assertFalse("地图位不算仪表地图的镜像", MapMirrors.any)
            assertEquals(712, replies.last().data.getInt("aw"))
            assertTrue(replies.last().data.getBoolean("active"))
            assertEquals(1, placed)
            assertEquals(listOf(700 to 526, 924 to 526), DeskScreen.slots(service))
            send(MapSurfaceEndpoint.TOUCH) {
                putIntArray("id", intArrayOf(0)); putFloatArray("x", floatArrayOf(.5f)); putFloatArray("y", floatArrayOf(2f))
                putBooleanArray("down", booleanArrayOf(true))
            }
            assertEquals(AirPlayContact(0, .5, 1.0, true), touched.single().single())
            send(MapSurfaceEndpoint.TOUCH) { putIntArray("id", intArrayOf(0)); putFloatArray("x", floatArrayOf()) }
            assertEquals("残缺的触摸不送", 1, touched.size)
            send(MapSurfaceEndpoint.DETACH) {}
            assertTrue(outputs.isEmpty())
            assertNull(DeskScreen.slot)
        } finally {
            DeskScreen.host = null
            MapMirrors.sink = null
            controller.destroy()
        }
    }
}
