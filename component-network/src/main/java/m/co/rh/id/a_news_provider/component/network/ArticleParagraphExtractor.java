package m.co.rh.id.a_news_provider.component.network;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.nodes.Node;
import org.jsoup.nodes.TextNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Extracts plain-text paragraphs from an HTML fragment in document order,
 * feeding the offline translation pipeline (issue #72): the translation
 * engine translates paragraph-sized blocks, so the HTML source (the cached
 * reader-mode content or the raw feed description) is first flattened into
 * text-only paragraph units.
 * <p>
 * Block-level text carriers are collected (p, h1-h6, li, blockquote, pre);
 * their {@code .text()} is used trimmed, skipping empties. Nested block
 * elements are collapsed to their OUTERMOST match (a
 * {@code <blockquote><p>…</p></blockquote>} yields one paragraph, not two)
 * so text is never duplicated. Loose text OUTSIDE any block (a description
 * like {@code <p>summary</p>plain tail}) is kept as one trailing paragraph.
 * When the fragment carries no block tags at all (plain-text feed
 * descriptions), the whole body text becomes one paragraph so such articles
 * stay translatable.
 * <p>
 * Lives in :component-network because that module owns HTML processing
 * (ArticleExtractor precedent) and keeps jsoup as an internal implementation
 * detail - the public API takes and returns plain Java types only, so no
 * jsoup type leaks to consumers. Stateless singleton, Provider-registered
 * (lazy) in {@code NetworkProviderModule} and resolved like any other
 * dependency; the no-arg constructor exists so tests can instantiate it
 * directly too. No mutable state, thread-safe by design.
 */
public final class ArticleParagraphExtractor {

    /**
     * The block-level elements whose text becomes one translation paragraph
     * each. Deliberately excludes div/span/section containers (they are layout
     * wrappers, not text blocks) - un-wrapped text still survives via the
     * whole-body fallback of {@link #extractParagraphs(String)}.
     */
    private static final String BLOCK_TAG_SELECTOR =
            "p, h1, h2, h3, h4, h5, h6, li, blockquote, pre";

    /**
     * Extracts the plain-text paragraphs of the given HTML fragment.
     *
     * @param html the HTML fragment, may be null or blank
     * @return the trimmed text of every top-level block element in document
     * order (or the whole body text as one paragraph when no block tags
     * exist); empty list when nothing usable is found. Never null.
     */
    public List<String> extractParagraphs(String html) {
        ArrayList<String> paragraphs = new ArrayList<>();
        if (html == null || html.trim().isEmpty()) {
            return paragraphs;
        }
        // parse as a BODY FRAGMENT: the inputs are article HTML fragments
        // (reader-mode cache, RSS description), never whole documents with
        // their own html/head scaffolding
        Document document = Jsoup.parseBodyFragment(html);
        for (Element block : document.select(BLOCK_TAG_SELECTOR)) {
            // a nested block (li inside a matched blockquote, p inside a
            // matched li…) is already covered by its outermost match's
            // .text() - taking both would duplicate the text
            if (hasMatchingAncestor(block)) {
                continue;
            }
            String text = block.text().trim();
            if (!text.isEmpty()) {
                paragraphs.add(text);
            }
        }
        // loose text OUTSIDE any matched block (a feed description like
        // "<p>summary</p>plain tail") must not be silently lost
        StringBuilder looseText = new StringBuilder();
        collectLooseText(document.body(), looseText);
        String loose = looseText.toString().trim();
        if (!loose.isEmpty()) {
            paragraphs.add(loose);
        }
        if (paragraphs.isEmpty()) {
            // no block tags at all (plain-text description): the whole text is
            // one paragraph, otherwise tag-less articles would be untranslatable
            String bodyText = document.body().text().trim();
            if (!bodyText.isEmpty()) {
                paragraphs.add(bodyText);
            }
        }
        return paragraphs;
    }

    /**
     * Collects the text of every text node that lies OUTSIDE any matched
     * block element (direct body text and text inside non-block wrappers
     * like div/span), so un-wrapped fragments of a description survive.
     *
     * @param element   the subtree to walk (started at the document body)
     * @param looseText the accumulator for the loose text
     */
    private void collectLooseText(Element element, StringBuilder looseText) {
        for (Node node : element.childNodes()) {
            if (node instanceof TextNode) {
                looseText.append(((TextNode) node).getWholeText()).append(' ');
            } else if (node instanceof Element) {
                Element child = (Element) node;
                if (!child.is(BLOCK_TAG_SELECTOR)) {
                    collectLooseText(child, looseText);
                }
            }
        }
    }

    /**
     * True when any DOM ancestor of the block is itself a matched block
     * element (the block is nested and must be skipped in favor of its
     * outermost match).
     *
     * @param block the matched block element
     * @return true when an ancestor also matches {@link #BLOCK_TAG_SELECTOR}
     */
    private boolean hasMatchingAncestor(Element block) {
        Element parent = block.parent();
        while (parent != null) {
            if (parent.is(BLOCK_TAG_SELECTOR)) {
                return true;
            }
            parent = parent.parent();
        }
        return false;
    }

    @Override
    public String toString() {
        return "ArticleParagraphExtractor";
    }
}
