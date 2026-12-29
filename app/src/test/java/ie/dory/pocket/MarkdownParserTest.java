package ie.dory.pocket;
import org.junit.Test;
import static org.junit.Assert.*;
import org.commonmark.parser.Parser;
import org.commonmark.renderer.html.HtmlRenderer;
import org.commonmark.ext.gfm.tables.TablesExtension;
import org.commonmark.ext.gfm.strikethrough.StrikethroughExtension;
import java.util.Arrays;

public class MarkdownParserTest {
    private String html(String source) {
        var extensions=Arrays.asList(TablesExtension.create(),StrikethroughExtension.create());
        return HtmlRenderer.builder().extensions(extensions).build()
            .render(Parser.builder().extensions(extensions).build().parse(source));
    }
    @Test public void inlineAndHeadings() {
        String result=html("# Heading\n\n**bold** and *italic* and `variable`");
        assertTrue(result.contains("<h1>Heading</h1>"));
        assertTrue(result.contains("<strong>bold</strong>"));
        assertTrue(result.contains("<em>italic</em>"));
        assertTrue(result.contains("<code>variable</code>"));
    }
    @Test public void listsAndQuotes() {
        String result=html("- one\n- two\n\n1. first\n2. next\n\n> quoted");
        assertTrue(result.contains("<ul>"));
        assertTrue(result.contains("<ol>"));
        assertTrue(result.contains("<blockquote>"));
    }
    @Test public void codePreservesContent() {
        String result=html("```python\nprint('**literal**')\n```");
        assertTrue(result.contains("language-python"));
        assertTrue(result.contains("**literal**"));
        assertFalse(result.contains("<strong>"));
    }
    @Test public void unfinishedFenceStillRenders() {
        assertTrue(html("```python\nprint('partial')").contains("partial"));
        assertTrue(html("**unfinished").contains("unfinished"));
    }
    @Test public void githubTableAndStrike() {
        String result=html("| A | B |\n|---|---|\n| x | y |\n\n~~old~~");
        assertTrue(result.contains("<table>"));
        assertTrue(result.contains("<td>x</td>"));
        assertTrue(result.contains("<del>old</del>"));
    }
    @Test public void linkLabelAndDestination() {
        String result=html("[example](https://example.com)");
        assertTrue(result.contains("href=\"https://example.com\""));
        assertTrue(result.contains(">example</a>"));
    }
}
