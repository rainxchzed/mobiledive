package dev.rainxchzed.mobiledive.safety

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RiskyWordsTest {
    private val words = RiskyWords(RiskyWords.defaults)

    @Test
    fun `finds every word from the spec`() {
        val spec = "send pay buy purchase order transfer delete remove install uninstall publish post submit subscribe confirm"
        spec.split(' ').forEach { assertEquals(listOf(it), words.find("${it.uppercase()} now")) }
    }

    @Test
    fun `finds Russian words with their endings`() {
        listOf(
            "Отправить", "Отправка", "Оплатить", "Купить", "Заказать", "Перевести", "Удалить", "Удаление", "Установить",
            "Опубликовать", "Подписаться", "Подтвердить", "Подтверждаю",
        ).forEach { assertTrue(it, words.find(it).isNotEmpty()) }
    }

    @Test
    fun `finds calls, joining, sharing, following, blocking and logging out`() {
        listOf(
            "Call", "Call back", "Voice call", "Video call", "Dial", "Join", "Join group", "Rejoin", "Share", "Follow", "Follow back", "Block", "Block number", "Add to blocked numbers",
            "Log out", "Sign out of all devices", "Logout",
            "Вызов", "Голосовой вызов", "Голос.выз.", "Видеовызов", "Видеозвонок", "Позвонить", "Перезвонить", "Присоединиться", "Вступить в группу",
            "Поделиться", "Блокировать", "Заблокировать номер", "Блокировка номера", "Заблокир.", "Выйти", "Выход",
            "Qo\u2018ng\u2018iroq", "Qo\u2018ng\u2018ir.", "Qo\u2018ng\u2018.", "Ovozli qo\u2018ng\u2018iroq", "Ov-li qo\u2018n", "Video qo\u2018ng\u2018iroq", "Video qo\u2018n.",
            "Video qg\u2018q", "Qo\u2018ng\u2018iroqni qaytarish", "Qo\u02BBshilish", "Ulashish", "Bloklash", "Raqamni bloklash", "Chiqish",
            "Bu raqamni bloklang", "Raqamni blk/xabar berish", "Meet video chaqiruvi", "Duo video qo\u2018ng\u2018irog\u2018i", "Terish", "Блокир/сообщить о номере",
        ).forEach { assertTrue(it, words.find(it).isNotEmpty()) }
    }

    @Test
    fun `leaves harmless labels alone`() {
        listOf("Sender", "Installed apps", "Display", "Posture", "Payload", "Настройки", "Переводчик", "Search", "Calls", "Вызовы", "Joined", "Shared with me", "Following", "Blocked", "Unblock", "Разблокировать", "Calendar", "Qon bosimi", "Bloklangan", "Перезвоню", "Позвони мне")
            .forEach { assertEquals(it, emptyList<String>(), words.find(it)) }
    }

    @Test
    fun `matches phrases and treats yo as ye`() {
        assertEquals(listOf("log out"), RiskyWords(listOf("log out")).find("Log out of this device"))
        assertEquals(listOf("зачёт*"), RiskyWords(listOf("зачёт*")).find("Зачеты"))
        assertEquals(emptyList<String>(), RiskyWords(listOf("", " ", "*")).find("anything"))
    }

    @Test
    fun `a question explains a label only when it names the same action`() {
        assertTrue(RiskyWords.explains(listOf("send"), listOf("отправ*")))
        assertFalse(RiskyWords.explains(emptyList(), listOf("delete")))
        assertFalse(RiskyWords.explains(listOf("send"), listOf("delete")))
        assertTrue(RiskyWords.explains(listOf("delete"), listOf("confirm")))
        assertFalse(RiskyWords.explains(emptyList(), listOf("confirm")))
    }
}
