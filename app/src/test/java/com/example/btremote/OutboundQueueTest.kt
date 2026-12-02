package com.example.btremote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean

class OutboundQueueTest {
    private lateinit var queue: OutboundQueue

    @Before
    fun setUp() {
        CarProtocol.resetSequence()
        queue = OutboundQueue(capacity = 4)
    }

    @Test
    fun joystickCoalescesToLatestValue() {
        queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, 10, 20), 1)
        queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, 30, 40), 1)

        val packet = queue.poll()!!
        assertEquals(30, packet.data[4].toInt())
        assertEquals(40, packet.data[5].toInt())
        queue.complete(packet)
        assertTrue(queue.isIdle)
        assertNull(queue.poll())
    }

    @Test
    fun stopThenArmIsWrittenInThatOrder() {
        queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, 50, 50), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 1)

        val stop = queue.poll()!!
        assertEquals(CarProtocol.CMD_STOP, stop.data[2].toInt())
        queue.complete(stop)
        val arm = queue.poll()!!
        assertEquals(CarProtocol.CMD_ARM, arm.data[2].toInt())
        queue.complete(arm)
        assertTrue(queue.isIdle)
    }

    @Test
    fun stopRemovesPendingArmAndJoystick() {
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 1)
        queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, 80, 80), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)

        val stop = queue.poll()!!
        assertEquals(CarProtocol.CMD_STOP, stop.data[2].toInt())
        queue.complete(stop)
        assertTrue(queue.isIdle)
        assertNull(queue.poll())
    }

    @Test
    fun stopArmStopCannotLeaveArmPending() {
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)

        val stop = queue.poll()!!
        assertEquals(CarProtocol.CMD_STOP, stop.data[2].toInt())
        queue.complete(stop)
        assertTrue(queue.isIdle)
        assertNull(queue.poll())
    }

    @Test
    fun armCannotEraseStopAlreadyBeingWritten() {
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)
        val firstStop = queue.poll()!! // 模拟 writer 已取出、尚未完成写出。

        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 1)
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)

        queue.complete(firstStop)
        val finalStop = queue.poll()!!
        assertEquals(CarProtocol.CMD_STOP, finalStop.data[2].toInt())
        queue.complete(finalStop)
        assertTrue(queue.isIdle)
        assertNull(queue.poll())
    }

    @Test
    fun controlFramesSurviveJoystickPressure() {
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 7)
        repeat(30) {
            queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, it, it), 7)
        }
        queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 7)

        val stop = queue.poll()!!
        assertEquals(CarProtocol.CMD_STOP, stop.data[2].toInt())
        queue.complete(stop)
        val arm = queue.poll()!!
        assertEquals(CarProtocol.CMD_ARM, arm.data[2].toInt())
        queue.complete(arm)
    }

    @Test
    fun concurrentTakerAndProducerKeepAccountingConsistent() {
        val taken = CountDownLatch(1)
        val errors = mutableListOf<Throwable>()
        val producerDone = AtomicBoolean(false)

        val consumer = Thread {
            try {
                while (true) {
                    val packet = queue.poll()
                    if (packet != null) {
                        queue.complete(packet)
                        if ((packet.data[2].toInt() and 0xFF) == CarProtocol.CMD_STOP) taken.countDown()
                    } else if (producerDone.get() && queue.isIdle) {
                        break
                    } else {
                        // 队列暂时为空但生产者尚未结束：稍后重试，不能直接退出。
                        Thread.sleep(1)
                    }
                }
            } catch (t: Throwable) {
                errors.add(t)
            }
        }
        consumer.start()

        repeat(500) {
            queue.enqueueJoystick(CarProtocol.frame(CarProtocol.CMD_JOYSTICK, it and 0x7F, 0), 1)
            if (it == 250) queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_STOP), 1)
        }
        producerDone.set(true)
        consumer.join(2000)

        assertTrue("Consumer thread must exit within timeout", !consumer.isAlive)
        assertTrue("complete() must never throw: $errors", errors.isEmpty())
        assertTrue("All packets must be accounted for", queue.isIdle)
        assertEquals("Exactly one STOP must be consumed", 0L, taken.count)
    }

    @Test
    fun concurrentTakerAndClearStaysConsistent() {
        val consumer = Thread {
            try {
                while (true) {
                    val packet = queue.poll() ?: break
                    queue.complete(packet)
                }
            } catch (t: Throwable) {
                throw AssertionError("complete() must never throw", t)
            }
        }
        consumer.start()

        repeat(200) {
            queue.enqueueControl(CarProtocol.frame(CarProtocol.CMD_ARM), 1)
            if (it % 7 == 0) queue.clear()
        }
        queue.clear()
        consumer.join(2000)

        assertTrue("Consumer thread must exit within timeout", !consumer.isAlive)
        assertTrue("clear() must reset pending accounting", queue.isIdle)
        assertNull(queue.poll())
    }
}
