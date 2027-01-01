package me.dartcv.nuke.runtime.log

enum class LogLevel { VERBOSE, DEBUG, INFO, WARN, ERROR }

fun interface LogSink {
    fun write(level: LogLevel, message: String, error: Throwable?)
}

/** Logging facade; v and d are removed from release builds by R8. A failing sink never reaches the caller. */
object Log {
    @Volatile
    var sink: LogSink = LogSink { _, _, _ -> }

    fun v(message: String) = write(LogLevel.VERBOSE, message, null)
    fun d(message: String) = write(LogLevel.DEBUG, message, null)
    fun i(message: String) = write(LogLevel.INFO, message, null)
    fun w(message: String, error: Throwable? = null) = write(LogLevel.WARN, message, error)
    fun e(message: String, error: Throwable? = null) = write(LogLevel.ERROR, message, error)

    private fun write(level: LogLevel, message: String, error: Throwable?) {
        try {
            sink.write(level, message, error)
        } catch (t: Throwable) {
            if (t is VirtualMachineError) throw t
        }
    }
}
