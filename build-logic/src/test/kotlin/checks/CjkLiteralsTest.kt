package checks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CjkLiteralsTest {
    private fun kt(src: String) = CjkLiterals.scan(src, SourceLanguage.KOTLIN).map { it.line }
    private fun ts(src: String) = CjkLiterals.scan(src, SourceLanguage.TYPESCRIPT).map { it.line }

    @Test fun flagsCjkInStringLiteralOncePerLine() = assertEquals(listOf(1), kt("val s = \"你好\""))
    @Test fun ignoresComments() = assertEquals(emptyList<Int>(), kt("// 注释\n/* 块注释 /* 嵌套 */ 仍是注释 */\n/** 文档 */\nval a = 1"))
    @Test fun slashesInsideStringDoNotStartComment() = assertEquals(listOf(1), kt("val u = \"https://example.com/路径\""))
    @Test fun escapedQuoteDoesNotEndString() = assertEquals(listOf(1), kt("val s = \"a\\\"//中\""))
    @Test fun rawStringsAndCharsAreChecked() = assertEquals(listOf(2, 4), kt("val r = \"\"\"\nline \"quoted\" 中文\n\"\"\"\nval c = '字'"))
    @Test fun templateExpressionsInsideStrings() = assertEquals(listOf(1), kt("val s = \"\${x}个\""))
    @Test fun ignoreMarkerExemptsLine() = assertEquals(emptyList<Int>(), kt("val s = \"中文\" // i18n-ignore"))
    @Test fun crlfLineNumbers() = assertEquals(listOf(2), kt("val a = 1\r\nval s = \"中\"\r\n"))
    @Test fun tsxTextAndTemplatesAreChecked() = assertEquals(listOf(1, 2), ts("const a = <div>设置</div>;\nconst b = `共 \${n} 条`;\n{/* 注释 */}"))

    @Test fun cjkCodePoints() {
        listOf('中', 'あ', 'ア', '한', 'ㄅ', '，').forEach { assertTrue("$it", CjkLiterals.isCjk(it.code)) }
        listOf('a', 'é', '1').forEach { assertFalse("$it", CjkLiterals.isCjk(it.code)) }
    }

    @Test fun languageFromExtension() {
        assertEquals(SourceLanguage.KOTLIN, SourceLanguage.of("A.kt"))
        assertEquals(SourceLanguage.JAVA, SourceLanguage.of("A.java"))
        assertEquals(SourceLanguage.TYPESCRIPT, SourceLanguage.of("a.tsx"))
        assertNull(SourceLanguage.of("a.py"))
    }
}
