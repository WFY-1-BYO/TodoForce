package com.todoforce.app.domain.time

/** 可注入时钟，便于单元测试固定“现在”。 */
fun interface AppClock {
    fun nowMillis(): Long
}

object RealClock : AppClock {
    override fun nowMillis(): Long = System.currentTimeMillis()
}
