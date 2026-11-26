package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.network.CasLoginStepResult
import cn.edu.bupt.cloud.network.JwglMobileClient
import cn.edu.bupt.cloud.network.UcloudClient
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Read-only live integration smoke test, gated behind BUPT_LIVE_TEST=1 and environment variables.
 * Never hardcodes credentials in source control.
 */
class LiveBuptSmokeTest {

    @Test
    fun readOnlyLiveVerification() {
        assumeTrue("Set BUPT_LIVE_TEST=1 to run live smoke test", System.getenv("BUPT_LIVE_TEST") == "1")
        val user = System.getenv("BUPT_USER").orEmpty()
        val jwglPwd = System.getenv("BUPT_JWGL_PWD").orEmpty()
        val casPwd = System.getenv("BUPT_CAS_PWD").orEmpty()
        assumeTrue(user.isNotBlank() && jwglPwd.isNotBlank() && casPwd.isNotBlank())

        // 1. Mobile JWGL login + curriculum + todayClassrooms
        val creds = JwglMobileClient.login(user, jwglPwd)
        assertTrue(creds.token.isNotBlank())

        val (_, snapshot) = JwglMobileClient.fetchCurriculum(creds)
        assertTrue("Expected courses from live JWGL", snapshot.courses.isNotEmpty())

        val (_, shaheRooms) = JwglMobileClient.fetchTodayClassrooms(creds, "04")
        assertTrue("Expected Shahe classrooms", shaheRooms.isNotEmpty())

        // 2. CAS + UCloud read-only undone/courses check
        val step = UcloudClient.beginCasLogin(user, casPwd)
        if (step is CasLoginStepResult.Success) {
            val (_, todos, courses) = UcloudClient.fetchUndoneAndCourses(step.session)
            assertTrue("Expected enrolled UCloud courses", courses.isNotEmpty())
            println("LIVE_SMOKE_OK courses=${snapshot.courses.size} rooms=${shaheRooms.size} ucCourses=${courses.size} ucTodos=${todos.size}")
        } else {
            println("LIVE_SMOKE_CAPTCHA_REQUIRED")
        }
    }
}
