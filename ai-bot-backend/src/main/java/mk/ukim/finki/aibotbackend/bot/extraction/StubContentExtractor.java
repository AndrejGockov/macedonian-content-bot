package mk.ukim.finki.aibotbackend.bot.extraction;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import mk.ukim.finki.aibotbackend.bot.browser.PageSnapshot;
import mk.ukim.finki.aibotbackend.model.dto.CreateExtractedPostDto;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.stereotype.Component;

/**
 * Placeholder so the application boots before the assignment is implemented.
 * TODO(student): Replace this bean with an extractor for your assigned social network.
 */
/**
 * Reddit content extractor, targeting old.reddit.com (subreddit listings,
 * user overview pages, and search results), whose server-rendered HTML is
 * far more stable to scrape than the new React-based UI.
 */
@Component
public class StubContentExtractor implements ContentExtractor {
    @Override
    public List<CreateExtractedPostDto> extract(PageSnapshot snapshot) {
        List<CreateExtractedPostDto> posts = new ArrayList<>();
        if (snapshot.domContent() == null) {
            return posts;
        }

        Document doc = Jsoup.parse(snapshot.domContent(), snapshot.url());
        Elements things = doc.select("div.thing[data-fullname]");

        for (Element thing : things) {
            String externalId = thing.attr("data-fullname");
            if (externalId.isBlank()) {
                continue;
            }

            String author = thing.attr("data-author");
            if (author.isBlank()) {
                Element authorLink = thing.selectFirst("a.author");
                author = authorLink != null ? authorLink.text() : null;
            }

            Element titleLink = thing.selectFirst("a.title");
            String title = titleLink != null ? titleLink.text() : null;

            Element selfText = thing.selectFirst("div.usertext-body div.md");
            String body = selfText != null ? selfText.text() : null;

            String content = title == null
                    ? body
                    : (body == null || body.isBlank() ? title : title + "\n\n" + body);
            if (content == null || content.isBlank()) {
                continue;
            }

            String permalink = thing.attr("data-permalink");
            String sourceUrl = permalink.isBlank()
                    ? snapshot.url()
                    : "https://old.reddit.com" + permalink;

            LocalDateTime postedAt = null;
            Element timeEl = thing.selectFirst("time[datetime]");
            if (timeEl != null) {
                try {
                    postedAt = LocalDateTime.ofInstant(
                            Instant.parse(timeEl.attr("datetime")), ZoneOffset.UTC);
                } catch (Exception ignored) {
                    // leave postedAt null if unparsable
                }
            }

            posts.add(new CreateExtractedPostDto(
                    externalId,
                    author,
                    content,
                    sourceUrl,
                    postedAt,
                    null, // filled in by the agentic loop via LanguageDetector
                    List.of()
            ));
        }

        return posts;
    }
}