package id.libratamentum.app.import

// Pembantu uraian XML (DOCX/EPUB) Android memakai parser XML Jsoup supaya bisa
// diuji di JVM tanpa ketergantungan Android. Nama tag/atribut dicocokkan tanpa
// awalan namespace ("w:p" dianggap "p").

import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import org.jsoup.parser.Parser

fun parseImportXml(xml: String): Document = Jsoup.parse(xml, "", Parser.xmlParser())

fun Element.xmlLocalName(): String = tagName().substringAfterLast(':').lowercase()

fun xmlElements(root: Element, local: String): List<Element> {
    val want = local.substringAfterLast(':').lowercase()
    return root.allElements.filter { it !== root && it.xmlLocalName() == want }
}

fun Element.xmlChild(local: String): Element? {
    val want = local.substringAfterLast(':').lowercase()
    return children().firstOrNull { it.xmlLocalName() == want }
}

fun Element.xmlAttr(local: String): String? {
    val want = local.substringAfterLast(':').lowercase()
    return attributes().firstOrNull { it.key.substringAfterLast(':').lowercase() == want }?.value
}

fun xmlProperty(root: Element, local: String): String {
    val want = local.lowercase()
    return xmlElements(root, want).firstOrNull { it.text().trim().isNotEmpty() }?.text()?.trim().orEmpty()
}
