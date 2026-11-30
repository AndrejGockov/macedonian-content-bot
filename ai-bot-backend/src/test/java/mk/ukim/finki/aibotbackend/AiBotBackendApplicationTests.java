package mk.ukim.finki.aibotbackend;

import mk.ukim.finki.aibotbackend.bot.browser.PageSnapshot;
import mk.ukim.finki.aibotbackend.bot.extraction.StubContentExtractor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.AssertionsForInterfaceTypes.assertThat;

@SpringBootTest
@Testcontainers
class AiBotBackendApplicationTests {
    @Container
    static PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16")
        .withDatabaseName("aibot_test")
        .withUsername("test")
        .withPassword("test");

    @DynamicPropertySource
    static void configureProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Test
    void extractsPostsFromSavedListing() throws Exception {
        String html = Files.readString(Path.of("src/test/resources/reddit-listing.html"));
        var snapshot = new PageSnapshot("https://old.reddit.com/r/mkd/", "mkd", html, null);

        var posts = new StubContentExtractor().extract(snapshot);

        assertThat(posts).isNotEmpty();
        assertThat(posts.get(0).externalId()).startsWith("t3_");
        assertThat(posts.get(0).sourceUrl()).startsWith("https://old.reddit.com/r/");
    }
}
