package com.dack.screentranslate.feature_dictionary;

import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiClient;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryApiParser;
import com.dack.screentranslate.feature_dictionary.data.remote.DictionaryEntryDto;

import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * Unit Test thuần JVM cho {@link DictionaryApiParser}, {@link DictionaryEntryDto} và {@link DictionaryApiClient}.
 */
public class DictionaryApiParserTest {

    private static final String SAMPLE_API_JSON = "["
            + "{"
            + "\"word\":\"hello\","
            + "\"phonetic\":\"\","
            + "\"phonetics\":["
            + "  {\"text\":\"/h\\u0259\\u02c8lo\\u028a/\",\"audio\":\"//example.com/hello-au.mp3\"},"
            + "  {\"text\":\"\",\"audio\":\"https://api.dictionaryapi.dev/media/hello-uk.mp3\"},"
            + "  {\"text\":\"\",\"audio\":\"https://api.dictionaryapi.dev/media/hello-us.mp3\"}"
            + "],"
            + "\"meanings\":["
            + "  {"
            + "    \"partOfSpeech\":\"exclamation\","
            + "    \"synonyms\":[\"greetings\",\"hi\"],"
            + "    \"antonyms\":[\"bye\"],"
            + "    \"definitions\":["
            + "      {"
            + "        \"definition\":\"used as a \\\"greeting\\\" or to begin a conversation.\","
            + "        \"example\":\"Hello there, Katie!\","
            + "        \"synonyms\":[\"hi\",\"hey\"],"
            + "        \"antonyms\":[\"goodbye\"]"
            + "      }"
            + "    ]"
            + "  },"
            + "  {"
            + "    \"partOfSpeech\":\"noun\","
            + "    \"definitions\":["
            + "      {\"definition\":\"an utterance of hello\"}"
            + "    ]"
            + "  }"
            + "]"
            + "}"
            + "]";

    @Test
    public void parseApiResponse_parsesPhoneticFallbackUsAudioPriorityAndMergedSynonyms() {
        DictionaryEntryDto dto = DictionaryApiParser.parseApiResponse(SAMPLE_API_JSON);

        assertNotNull(dto);
        assertEquals("hello", dto.getWord());
        assertEquals("/h\u0259\u02c8lo\u028a/", dto.getPhonetic());
        assertEquals("https://api.dictionaryapi.dev/media/hello-us.mp3", dto.getAudioUrl());
        assertEquals("exclamation", dto.getPrimaryPartOfSpeech());
        assertEquals("used as a \"greeting\" or to begin a conversation.", dto.getPrimaryDefinition());
        assertEquals("Hello there, Katie!", dto.getPrimaryExample());

        assertEquals(2, dto.getMeanings().size());
        DictionaryEntryDto.MeaningDto first = dto.getMeanings().get(0);
        assertEquals(Arrays.asList("hi", "hey", "greetings"), first.getSynonyms());
        assertEquals(Arrays.asList("goodbye", "bye"), first.getAntonyms());
        assertEquals("noun", dto.getMeanings().get(1).getPartOfSpeech());
        assertNull(dto.getMeanings().get(1).getExample());
    }

    @Test
    public void parseApiResponse_prefersRootPhoneticUkOverOtherAndNormalizesProtocolRelativeAudio() {
        String ukJson = "[{\"word\":\"colour\",\"phonetic\":\"/ˈkʌl.ə/\",\"phonetics\":["
                + "{\"text\":\"/other/\",\"audio\":\"//cdn.example.com/colour-au.mp3\"},"
                + "{\"text\":\"\",\"audio\":\"//cdn.example.com/colour-uk.mp3\"}"
                + "],\"meanings\":[{\"partOfSpeech\":\"noun\",\"definitions\":[{\"definition\":\"hue\"}]}]}]";

        DictionaryEntryDto ukDto = DictionaryApiParser.parseApiResponse(ukJson);
        assertNotNull(ukDto);
        assertEquals("/ˈkʌl.ə/", ukDto.getPhonetic());
        assertEquals("https://cdn.example.com/colour-uk.mp3", ukDto.getAudioUrl());

        String fallbackJson = "[{\"word\":\"alpha\",\"phonetics\":["
                + "{\"audio\":\"//cdn.example.com/alpha.mp3\"}"
                + "],\"meanings\":[{\"partOfSpeech\":\"noun\",\"definitions\":[{\"definition\":\"first letter\"}]}]}]";
        DictionaryEntryDto fbDto = DictionaryApiParser.parseApiResponse(fallbackJson);
        assertNotNull(fbDto);
        assertEquals("https://cdn.example.com/alpha.mp3", fbDto.getAudioUrl());
    }

    @Test
    public void parseApiResponse_returnsNullOnMalformedEmptyOr404Object() {
        assertNull(DictionaryApiParser.parseApiResponse(null));
        assertNull(DictionaryApiParser.parseApiResponse(""));
        assertNull(DictionaryApiParser.parseApiResponse("   "));
        assertNull(DictionaryApiParser.parseApiResponse("[]"));
        assertNull(DictionaryApiParser.parseApiResponse("{\"title\":\"No Definitions Found\"}"));
        assertNull(DictionaryApiParser.parseApiResponse("[{\"word\":\"hello\""));
        assertNull(DictionaryApiParser.parseApiResponse("[{\"word\":\"hello\"}] trailing"));
        assertNull(DictionaryApiParser.parseApiResponse("not json"));
    }

    @Test
    public void cacheJson_roundTripsLosslesslyIncludingEscapesAndNulls() {
        DictionaryEntryDto original = new DictionaryEntryDto(
                "serendipity",
                "/ˌser.ənˈdɪp.ə.ti/",
                "https://api.dictionaryapi.dev/media/serendipity-us.mp3",
                Arrays.asList(
                        new DictionaryEntryDto.MeaningDto(
                                "noun",
                                "Finding \"valuable\" things\\ideas\nby chance.",
                                "Meeting her was pure serendipity.",
                                Arrays.asList("chance", "fortune"),
                                Collections.singletonList("misfortune")
                        ),
                        new DictionaryEntryDto.MeaningDto(
                                null,
                                "Secondary definition without example",
                                null,
                                Collections.emptyList(),
                                Collections.emptyList()
                        )
                )
        );

        String cacheJson = DictionaryApiParser.toCacheJson(original);
        assertFalse(cacheJson.isEmpty());

        DictionaryEntryDto restored = DictionaryApiParser.fromCacheJson(cacheJson);
        assertEquals(original, restored);

        assertEquals("", DictionaryApiParser.toCacheJson(null));
        assertNull(DictionaryApiParser.fromCacheJson(null));
        assertNull(DictionaryApiParser.fromCacheJson(""));
        assertNull(DictionaryApiParser.fromCacheJson("{}"));
        assertNull(DictionaryApiParser.fromCacheJson("{broken"));
    }

    @Test
    public void apiClient_handles200Found404NotFoundEmptyArrayAndNetworkErrors() {
        AtomicReference<String> requestedUrl = new AtomicReference<>();
        AtomicInteger connectTimeout = new AtomicInteger();
        AtomicInteger readTimeout = new AtomicInteger();

        DictionaryApiClient client = new DictionaryApiClient((url, cTimeout, rTimeout) -> {
            requestedUrl.set(url);
            connectTimeout.set(cTimeout);
            readTimeout.set(rTimeout);

            if (url.endsWith("/hello")) {
                return new DictionaryApiClient.HttpResponse(200, SAMPLE_API_JSON);
            }
            if (url.endsWith("/ice%20cream")) {
                return new DictionaryApiClient.HttpResponse(404, "{\"title\":\"No Definitions Found\"}");
            }
            if (url.endsWith("/empty")) {
                return new DictionaryApiClient.HttpResponse(200, " [ \n\t ] ");
            }
            if (url.endsWith("/badjson")) {
                return new DictionaryApiClient.HttpResponse(200, "<html>error</html>");
            }
            if (url.endsWith("/servererr")) {
                return new DictionaryApiClient.HttpResponse(503, "unavailable");
            }
            throw new IOException("No network");
        });

        // 200 FOUND + timeout verification
        DictionaryApiClient.ApiResult found = client.fetchWord("  Hello  ");
        assertEquals(DictionaryApiClient.LookupOutcome.FOUND, found.getOutcome());
        assertTrue(found.isFound());
        assertNotNull(found.getEntry());
        assertEquals("hello", found.getEntry().getWord());
        assertEquals(DictionaryApiClient.CONNECT_TIMEOUT_MS, connectTimeout.get());
        assertEquals(DictionaryApiClient.READ_TIMEOUT_MS, readTimeout.get());

        // 404 NOT_FOUND + RFC 3986 %20 path encoding
        DictionaryApiClient.ApiResult notFound = client.fetchWord("ice cream");
        assertEquals(DictionaryApiClient.LookupOutcome.NOT_FOUND, notFound.getOutcome());
        assertEquals(DictionaryApiClient.BASE_URL + "ice%20cream", requestedUrl.get());

        // Whitespace-padded empty JSON array -> NOT_FOUND
        assertEquals(DictionaryApiClient.LookupOutcome.NOT_FOUND, client.fetchWord("empty").getOutcome());

        // Malformed 200 -> ERROR
        assertEquals(DictionaryApiClient.LookupOutcome.ERROR, client.fetchWord("badjson").getOutcome());

        // HTTP 503 -> ERROR
        assertEquals(DictionaryApiClient.LookupOutcome.ERROR, client.fetchWord("servererr").getOutcome());

        // IOException -> ERROR
        DictionaryApiClient.ApiResult ioError = client.fetchWord("offline");
        assertEquals(DictionaryApiClient.LookupOutcome.ERROR, ioError.getOutcome());
        assertTrue(ioError.getError() instanceof IOException);

        // Blank word -> NOT_FOUND without hitting transport
        requestedUrl.set(null);
        assertEquals(DictionaryApiClient.LookupOutcome.NOT_FOUND, client.fetchWord("   ").getOutcome());
        assertNull(requestedUrl.get());
    }
}
