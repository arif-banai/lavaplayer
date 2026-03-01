package com.sedmelluq.discord.lavaplayer.source.youtube

import com.sedmelluq.discord.lavaplayer.tools.http.HttpContextFilter
import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterface
import com.sedmelluq.discord.lavaplayer.tools.io.HttpInterfaceManager
import org.apache.http.HttpEntity
import org.apache.http.StatusLine
import org.apache.http.client.methods.CloseableHttpResponse
import org.apache.http.client.methods.HttpUriRequest
import org.apache.http.entity.ByteArrayEntity
import org.apache.http.impl.client.HttpClientBuilder
import org.apache.http.message.BasicStatusLine
import org.apache.http.ProtocolVersion
import spock.lang.Specification

import java.nio.charset.StandardCharsets
import java.util.ArrayDeque
import java.util.function.Consumer
import java.util.function.Function

class YoutubeAccessTokenTrackerSpec extends Specification {
    def "fetchVisitorId parses utf8 json stream without mojibake"() {
        given:
        def json = '{"responseContext":{"visitorData":"посетитель-123"}}'
        def manager = staticManager(queueHttpInterface(responseWithUtf8Body(json)))
        def tracker = new YoutubeAccessTokenTracker(manager, "email@example.com", "secret")

        when:
        def visitorId = invokePrivate(tracker, "fetchVisitorId", [] as Object[])

        then:
        visitorId == "посетитель-123"
    }

    def "requestAccessToken android branch decodes utf8 map payload safely"() {
        given:
        def manager = staticManager(queueHttpInterface())
        def tracker = new YoutubeAccessTokenTracker(manager, "email@example.com", "secret")
        setPrivateField(tracker, "masterToken", "master-token")
        setPrivateField(tracker, "masterTokenFromTV", false)

        def body = "Auth=токен-доступа\nExpiresInDurationSec=3600\n"
        def httpInterface = queueHttpInterface(responseWithUtf8Body(body))

        when:
        def token = invokePrivate(tracker, "requestAccessToken", [httpInterface] as Object[], HttpInterface)

        then:
        token == "токен-доступа"
    }

    def "requestAccessToken android branch keeps ascii behavior unchanged"() {
        given:
        def manager = staticManager(queueHttpInterface())
        def tracker = new YoutubeAccessTokenTracker(manager, "email@example.com", "secret")
        setPrivateField(tracker, "masterToken", "master-token")
        setPrivateField(tracker, "masterTokenFromTV", false)

        def body = "Auth=access-token\nExpiresInDurationSec=3600\n"
        def httpInterface = queueHttpInterface(responseWithUtf8Body(body))

        when:
        def token = invokePrivate(tracker, "requestAccessToken", [httpInterface] as Object[], HttpInterface)

        then:
        token == "access-token"
    }

    def "fetchTVScript and extractIdentity preserve utf8 credentials"() {
        given:
        def manager = staticManager(queueHttpInterface())
        def tracker = new YoutubeAccessTokenTracker(manager, "email@example.com", "secret")

        def tvPage = '<html><script id="base-js" src="/s/player/тест.js" nonce="abc123"></script></html>'
        def script = 'var x={clientId:"идентификатор",\nclientSecret:"секрет-ключ"};'
        def httpInterface = queueHttpInterface(
            responseWithUtf8Body(tvPage),
            responseWithUtf8Body(script)
        )

        when:
        def cachedAuthScript = invokePrivate(tracker, "fetchTVScript", [httpInterface] as Object[], HttpInterface)

        then:
        readField(cachedAuthScript, "clientId") == "идентификатор"
        readField(cachedAuthScript, "clientSecret") == "секрет-ключ"
    }

    private static HttpInterfaceManager staticManager(HttpInterface httpInterface) {
        return [
            getInterface        : { -> httpInterface },
            configureRequests   : { Function ignored -> },
            configureBuilder    : { Consumer<HttpClientBuilder> ignored -> },
            setHttpContextFilter: { HttpContextFilter ignored -> },
            close               : { -> }
        ] as HttpInterfaceManager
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

    private static void setPrivateField(Object target, String fieldName, Object value) {
        def field = target.getClass().getDeclaredField(fieldName)
        field.setAccessible(true)
        field.set(target, value)
    }

    private static Object readField(Object target, String fieldName) {
        def field = target.getClass().getDeclaredField(fieldName)
        field.setAccessible(true)
        return field.get(target)
    }

    private static <T> T invokePrivate(Object target, String methodName, Object[] args, Class<?>... argTypes) {
        def method = target.getClass().getDeclaredMethod(methodName, argTypes)
        method.setAccessible(true)
        return (T) method.invoke(target, args)
    }
}
