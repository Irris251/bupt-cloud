package cn.edu.bupt.cloud

import android.app.Application

/**
 * Intentionally minimal Application subclass so cold startup does zero blocking I/O
 * on the main thread.
 */
class BuptCloudApplication : Application()
