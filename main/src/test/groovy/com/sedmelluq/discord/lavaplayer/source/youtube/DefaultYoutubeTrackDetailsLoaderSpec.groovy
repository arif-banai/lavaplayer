package com.sedmelluq.discord.lavaplayer.source.youtube

import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface
import org.apache.http.HttpEntity
import org.apache.http.StatusLine
import org.apache.http.client.methods.CloseableHttpResponse
import org.apache.http.client.methods.HttpUriRequest
import org.apache.http.entity.ByteArrayEntity
import org.apache.http.message.BasicStatusLine
import org.apache.http.ProtocolVersion
import spock.lang.Specification

import java.nio.charset.StandardCharsets
import java.util.ArrayDeque

class DefaultYoutubeTrackDetailsLoaderSpec extends Specification {
    def "fetchScript preserves cyrillic jsUrl from utf8 payload without charset header"() {
        given:
        def loader = new DefaultYoutubeTrackDetailsLoader()
        def html = '<html><body>Привет "jsUrl":"\\/s\\/player\\/тест.js"</body></html>'
        def httpInterface = queueHttpInterface(responseWithUtf8Body(html))

        when:
        def scriptUrl = invokePrivate(loader, "fetchScript", ["abc123", httpInterface] as Object[], String, HttpInterface)

        then:
        scriptUrl == "/s/player/тест.js"
    }

    def "fetchScript keeps ascii behavior unchanged"() {
        given:
        def loader = new DefaultYoutubeTrackDetailsLoader()
        def html = '<html><body>"jsUrl":"\\/s\\/player\\/base.js"</body></html>'
        def httpInterface = queueHttpInterface(responseWithUtf8Body(html))

        when:
        def scriptUrl = invokePrivate(loader, "fetchScript", ["abc123", httpInterface] as Object[], String, HttpInterface)

        then:
        scriptUrl == "/s/player/base.js"
    }

    private static HttpInterface queueHttpInterface(CloseableHttpResponse... responses) {
        def queue = new ArrayDeque<CloseableHttpResponse>(responses as List)
        return new HttpInterface(null, null, false, null) {
            @Override
            CloseableHttpResponse execute(HttpUriRequest request) {
                if (queue.isEmpty()) {
                    throw new AssertionError("No queued HTTP response for request " + request.URI)
                }
                return queue.removeFirst()
            }

            @Override
            void close() {
                // no-op for tests
            }
        }
    }

    private static CloseableHttpResponse responseWithUtf8Body(String body) {
        HttpEntity entity = new ByteArrayEntity(body.getBytes(StandardCharsets.UTF_8))
        StatusLine statusLine = new BasicStatusLine(new ProtocolVersion("HTTP", 1, 1), 200, "OK")

        return [
            getEntity   : { -> entity },
            getStatusLine: { -> statusLine },
            close       : { -> }
        ] as CloseableHttpResponse
    }

    private static <T> T invokePrivate(Object target, String methodName, Object[] args, Class<?>... argTypes) {
        def method = target.getClass().getDeclaredMethod(methodName, argTypes)
        method.setAccessible(true)
        return (T) method.invoke(target, args)
    }
}
