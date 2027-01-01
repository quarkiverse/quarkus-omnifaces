package io.quarkiverse.omnifaces.it;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Response;

import io.quarkiverse.playwright.InjectPlaywright;
import io.quarkiverse.playwright.WithPlaywright;
import io.quarkus.test.common.http.TestHTTPResource;
import io.quarkus.test.junit.QuarkusTest;

@QuarkusTest
@WithPlaywright
public class OmnifacesResourceTest {

    @InjectPlaywright
    BrowserContext context;

    @TestHTTPResource("/index.xhtml")
    URL index;

    @TestHTTPResource("/jakarta.faces.resource/faces.js.xhtml?ln=jakarta.faces")
    URI facesJs;

    @Test
    public void shouldCompressWithGzip() throws Exception {
        final HttpResponse<byte[]> response = getFacesJs("gzip");
        try (InputStream body = new GZIPInputStream(new ByteArrayInputStream(response.body()))) {
            assertThat(new String(body.readAllBytes(), StandardCharsets.UTF_8)).contains("faces.ajax");
        }
    }

    @Test
    public void shouldCompressWithDeflate() throws Exception {
        final HttpResponse<byte[]> response = getFacesJs("deflate");
        try (InputStream body = new InflaterInputStream(new ByteArrayInputStream(response.body()))) {
            assertThat(new String(body.readAllBytes(), StandardCharsets.UTF_8)).contains("faces.ajax");
        }
    }

    private HttpResponse<byte[]> getFacesJs(String encoding) throws Exception {
        final HttpRequest request = HttpRequest.newBuilder(facesJs).header("Accept-Encoding", encoding).build();
        final HttpResponse<byte[]> response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofByteArray());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.headers().firstValue("Content-Encoding")).hasValue(encoding);
        return response;
    }

    @Test
    public void shouldOpenIndexPage() throws Exception {
        final Page page = context.newPage();
        Response response = page.navigate(index.toString());
        Assertions.assertEquals("OK", response.statusText());

        page.waitForLoadState();

        String title = page.title();
        Assertions.assertEquals("Quarkiverse OmniFaces", title);

        Locator message = page.locator("#message");
        assertThat(message).isNotNull();
        assertThat(message.innerText()).isEqualTo("Hello from OmniFaces ViewScope!");
    }

}
