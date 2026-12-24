package com.learnwiremock.service;

import com.github.tomakehurst.wiremock.common.ConsoleNotifier;
import com.github.tomakehurst.wiremock.http.Fault;
import com.github.tomakehurst.wiremock.junit5.WireMockExtension;
import com.learnwiremock.config.MoviesClientProperties;
import com.learnwiremock.config.WebClientConfig;
import com.learnwiremock.exception.MovieErrorResponseException;
import io.netty.handler.timeout.ReadTimeoutException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.RegisterExtension;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.netty.http.client.PrematureCloseException;

import java.net.ConnectException;
import java.time.Duration;

import static com.github.tomakehurst.wiremock.client.WireMock.*;
import static com.github.tomakehurst.wiremock.core.WireMockConfiguration.wireMockConfig;
import static com.learnwiremock.constants.MovieAppConstants.GET_ALL_MOVIES_V1;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * How the client behaves when the service fails: error statuses, broken connections and slow answers.
 * <p>
 * The client wraps every failure in the same {@link MovieErrorResponseException}, so checking only that
 * type would also accept a wrong URL or a typo in the test. Each test therefore checks the cause too.
 */
class MoviesRestClientServerErrorTest {

    private static final int RESPONSE_TIMEOUT_SECONDS = 1;

    @RegisterExtension
    static WireMockExtension wireMock = WireMockExtension.newInstance()
            .options(wireMockConfig()
                    .dynamicPort()
                    .notifier(new ConsoleNotifier(false)))
            .failOnUnmatchedRequests(true)
            .build();

    private MoviesRestClient moviesRestClient;

    @BeforeEach
    void setup() {
        moviesRestClient = clientFor(wireMock.baseUrl());
    }

    /** The application's own WebClient, only with a shorter timeout so that the tests stay fast. */
    private static MoviesRestClient clientFor(String baseUrl) {
        return new MoviesRestClient(new WebClientConfig().moviesWebClient(
                new MoviesClientProperties(baseUrl, 1_000, RESPONSE_TIMEOUT_SECONDS)));
    }

    @Test
    @DisplayName("500 Internal Server Error — GET all movies")
    void retrieveAllMovies500Test() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(serverError()));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasMessage("Internal Server Error")
                .hasCauseInstanceOf(WebClientResponseException.InternalServerError.class);
    }

    @Test
    @DisplayName("503 Service Unavailable — GET all movies")
    void retrieveAllMovies503Test() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(serviceUnavailable()));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasMessage("Service Unavailable")
                .hasCauseInstanceOf(WebClientResponseException.ServiceUnavailable.class);
    }

    @Test
    @DisplayName("Fault: EMPTY_RESPONSE — connection closed before response is sent")
    void retrieveAllMoviesFaultEmptyResponseTest() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(aResponse().withFault(Fault.EMPTY_RESPONSE)));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasCauseInstanceOf(WebClientRequestException.class)
                .hasRootCauseInstanceOf(PrematureCloseException.class);
    }

    @Test
    @DisplayName("Fault: RANDOM_DATA_THEN_CLOSE — garbled bytes then connection close")
    void retrieveAllMoviesFaultRandomDataTest() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(aResponse().withFault(Fault.RANDOM_DATA_THEN_CLOSE)));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasCauseInstanceOf(WebClientRequestException.class);
    }

    @Test
    @DisplayName("Service not running — connection refused")
    void connectionRefusedTest() {
        // port 1 is reserved and nothing listens there
        assertThatThrownBy(() -> clientFor("http://localhost:1").retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasCauseInstanceOf(WebClientRequestException.class)
                .hasRootCauseInstanceOf(ConnectException.class);
    }

    @Test
    @DisplayName("Timeout: a fixed 3-second delay exceeds the 1-second response timeout")
    void latencyAndTimeoutFixedDelayTest() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(okJson("[]").withFixedDelay(3_000)));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasRootCauseInstanceOf(ReadTimeoutException.class);
    }

    @Test
    @DisplayName("Timeout: a random delay of 2–3 seconds exceeds the 1-second response timeout")
    void latencyAndTimeoutRandomDelayTest() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(okJson("[]").withUniformRandomDelay(2_000, 3_000)));

        assertThatThrownBy(() -> moviesRestClient.retrieveAllMovies())
                .isInstanceOf(MovieErrorResponseException.class)
                .hasRootCauseInstanceOf(ReadTimeoutException.class);
    }

    @Test
    @DisplayName("No timeout: a body that trickles in for 2 seconds, because only the pauses are measured")
    void slowTrickleIsNotATimeoutTest() {
        wireMock.stubFor(get(urlPathEqualTo(GET_ALL_MOVIES_V1))
                .willReturn(okJson("[{\"movie_id\": 1}]").withChunkedDribbleDelay(5, 2_000)));

        long start = System.nanoTime();
        assertThat(moviesRestClient.retrieveAllMovies()).hasSize(1);
        assertThat(Duration.ofNanos(System.nanoTime() - start))
                .isGreaterThan(Duration.ofSeconds(RESPONSE_TIMEOUT_SECONDS));
    }
}
