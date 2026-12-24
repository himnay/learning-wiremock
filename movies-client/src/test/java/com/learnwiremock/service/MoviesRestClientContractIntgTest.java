package com.learnwiremock.service;

import com.learnwiremock.config.MoviesClientProperties;
import com.learnwiremock.config.WebClientConfig;
import com.learnwiremock.dto.Movie;
import com.learnwiremock.exception.MovieErrorResponseException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cloud.contract.stubrunner.StubFinder;
import org.springframework.cloud.contract.stubrunner.spring.AutoConfigureStubRunner;
import org.springframework.cloud.contract.stubrunner.spring.StubRunnerProperties;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Consumer side of Spring Cloud Contract — unlike the hand-written WireMock
 * stubs in {@link MoviesRestClientTest}, the stubs here are generated from the
 * contracts in movies-service, whose build checks the same contracts against
 * the real {@code MovieController}. One test per contract.
 * <p>
 * Requires the producer stubs jar in the local repository first:
 * {@code mvn install -pl movies-service} (produces movies-service-*-stubs.jar).
 */
@SpringBootTest
@AutoConfigureStubRunner(
        ids = "com.learnwiremock:movies-service:+:stubs",        // group:artifact:version:classifier, on a random port
        stubsMode = StubRunnerProperties.StubsMode.LOCAL)        // resolve stubs jar from ~/.m2
class MoviesRestClientContractIntgTest {

    @Autowired
    private StubFinder stubs;

    private MoviesRestClient moviesRestClient;

    @BeforeEach
    void setup() {
        String stubUrl = stubs.findStubUrl("com.learnwiremock", "movies-service").toString();
        moviesRestClient = new MoviesRestClient(new WebClientConfig().moviesWebClient(
                new MoviesClientProperties(stubUrl, 1_000, 5)));
    }

    @Test
    void retrieveMovieById_againstProducerVerifiedStub() {
        Movie movie = moviesRestClient.retrieveMovieById(1);

        assertNotNull(movie);
        assertEquals(1L, movie.getMovie_id());
        assertEquals("Batman Begins", movie.getName());
        assertEquals(2005, movie.getYear());
        assertEquals("Christian Bale, Katie Holmes , Liam Neeson", movie.getCast());
        assertEquals(LocalDate.of(2005, 6, 15), movie.getRelease_date());
    }

    @Test
    void unknownMovieId_againstProducerVerifiedStub() {
        var ex = assertThrows(MovieErrorResponseException.class, () -> moviesRestClient.retrieveMovieById(100));

        // the body tells the contract's answer apart from WireMock's own 404 for an unknown request
        var cause = (WebClientResponseException) ex.getCause();
        assertTrue(cause.getResponseBodyAsString().contains("No Movie Available with the given Id - 100"));
    }

    /** The stub answers only if the client sends exactly the JSON that the contract describes. */
    @Test
    void addNewMovie_againstProducerVerifiedStub() {
        Movie created = moviesRestClient.addNewMovie(Movie.builder()
                .name("Eternals")
                .year(2021)
                .cast("Angelina Jolie, Salma Hayek, Gemma Chan")
                .release_date(LocalDate.of(2021, 10, 18))
                .build());

        assertNotNull(created.getMovie_id());
        assertEquals("Eternals", created.getName());
    }
}
