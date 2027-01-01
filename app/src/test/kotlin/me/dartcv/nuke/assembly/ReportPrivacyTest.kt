package me.dartcv.nuke.assembly

import org.junit.Assert.assertEquals
import org.junit.Test

class ReportPrivacyTest {
    @Test fun idsOfPeopleAndGroupsKeepOnlyTheirEnds() {
        for ((text, masked) in mapOf(
            "from wxid_a1b2c3d4e5f622 to" to "from wxid_a1**********22 to",
            "wxid_a1b2c3d4e5f622:12" to "wxid_a1**********22:12",
            "gh_3dfda90e39d6" to "gh_3d********d6",
            "12345678901@chatroom" to "12*******01@chatroom",
            "a1b2c3d4@im.chatroom" to "a1****d4@im.chatroom",
            "abc-def_12@openim" to "ab******12@openim",
            "v3_020b3826fd@stranger" to "v3*********fd@stranger",
            "uin=1234567890" to "uin=12******90",
        )) assertEquals(masked, ReportPrivacy.mask(text))
    }

    @Test fun whatNamesNobodyStays() {
        for (text in listOf("feature=chat.rotate_avatars api=102", "code 1234 after 1500 ms", "wxid_", "at a.b.gh_c(D.kt:12)")) {
            assertEquals(text, ReportPrivacy.mask(text))
        }
    }

    @Test fun pathsAreLeftOut() = assertEquals("open <path> failed", ReportPrivacy.mask("open /data/user/0/com.tencent.mm/MicroMsg/a1b2/image2 failed"))
}
