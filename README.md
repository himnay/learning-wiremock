# <span style="color:hsl(316,80%,58%)">Learning WireMock & Spring Cloud Contract</span>

![WireMock](image/wiremock-oss-logo.png)

How do you test code that calls another service? This project answers it with a small movies API and a client for it. [WireMock](https://wiremock.org/) plays the service in the client's tests, and [Spring Cloud Contract](https://spring.io/projects/spring-cloud-contract) makes sure that WireMock and the real service say the same thing.

<a id="table-of-contents"></a>
## <span style="color:hsl(94,80%,58%)"><a name="h-00-table-of-contents"><img src="images/icons/heading/README/00-table-of-contents.svg" height="36" align="middle" alt="Table of contents"></a></span>

1. 🌐 [Why mock an HTTP service?](#why-mock)
2. ⚙️ [How does WireMock work?](#how-wiremock-works)
3. ✍️ [How do you write a WireMock test?](#writing-tests)
    - 3.1 [Start the server](#start-the-server)
    - 3.2 [Say which requests match](#matching)
    - 3.3 [Say what comes back](#responses)
    - 3.4 [Check what the client sent](#verify)
4. 🪤 [When does a test pass although the client is broken?](#false-green)
5. 💥 [How do you test failures and slow answers?](#faults-and-timeouts)
6. 🔀 [How do you mix stubs with a real service?](#proxying)
7. 🤝 [How do you keep stubs and service in step?](#contracts)
    - 7.1 [The idea](#contracts-idea)
    - 7.2 [The contract](#contracts-contract)
    - 7.3 [The service's side](#contracts-producer)
    - 7.4 [The client's side](#contracts-consumer)
    - 7.5 [Contracts for messages](#contracts-messages)
8. ⚖️ [WireMock, Spring Cloud Contract or Pact?](#comparison)
9. 🚀 [Running the project](#running)
10. 📚 [Further reading](#further-reading)

<a id="why-mock"></a>
## <span style="color:hsl(231,80%,58%)">1. 🌐 <a name="h-01-why-mock-an-http-service"><img src="images/icons/heading/README/01-why-mock-an-http-service.svg" height="36" align="middle" alt="Why mock an HTTP service?"></a></span>

The class to test here is `MoviesRestClient`. It calls the movies service over HTTP. You could test it against the real service, but that is slow, the service must be running, and it won't return a 500 or drop the connection just because your test needs it.

So in the tests, a stand-in answers instead. WireMock is a real HTTP server that runs inside the test and says exactly what you told it to say:

```mermaid
flowchart LR
    subgraph Production
        C1[movies-client] -->|HTTP| S1[movies-service]
    end
    subgraph Test
        T[JUnit test] -->|"1. when asked X, answer Y"| W[WireMock]
        C2[movies-client] -->|2. HTTP| W
        T -->|3. what were you asked?| W
    end
```

You could also replace the `WebClient` with a Mockito mock. But then nothing would test the URL, the JSON, the status handling or the timeouts, and those are what usually goes wrong in a client. With WireMock, the client does everything it does in production, only against another address.

One weakness remains: the stand-in says what *you* believe the service says. If that is wrong, or the service changes, your tests stay green. Section 7 closes this gap.

<a id="how-wiremock-works"></a>
## <span style="color:hsl(9,80%,58%)">2. ⚙️ <a name="h-02-how-does-wiremock-work"><img src="images/icons/heading/README/02-how-does-wiremock-work.svg" height="36" align="middle" alt="How does WireMock work?"></a></span>

You give WireMock a list of **stubs**. A stub is a rule with two halves: which requests it matches, and what to answer. For each request, WireMock looks for a matching stub and also writes the request into its **journal**, so that a test can ask later what arrived.

```mermaid
flowchart LR
    REQ[Request] --> M{Does a stub match?}
    M -->|yes| OUT[The stub's answer]
    M -->|no| NM[404 from WireMock itself]
    REQ --> J[(Journal)]
    J --> V["verify(…)"]
```

Two details matter in practice:

- **If several stubs match, the one added last wins.** WireMock doesn't look for the "most specific" one. To decide it yourself, use `.atPriority(n)`; the lowest number wins, and the default is 5.
- **If no stub matches, WireMock answers 404** and adds the *near misses*, the stubs that came closest. A typo in a path shows up there. `new ConsoleNotifier(true)` prints WireMock's log to the console, which helps while you are debugging.

<a id="writing-tests"></a>
## <span style="color:hsl(16,80%,58%)">3. ✍️ <a name="h-03-how-do-you-write-a-wiremock-test"><img src="images/icons/heading/README/03-how-do-you-write-a-wiremock-test.svg" height="36" align="middle" alt="How do you write a WireMock test?"></a></span>

This is a complete test. The next four parts explain it line by line and show the alternatives.

```java
@RegisterExtension
static WireMockExtension wireMock = WireMockExtension.newInstance()
        .options(wireMockConfig().dynamicPort())
        .failOnUnmatchedRequests(true)
        .build();

@Test
void retrieveMovieByYear() {
    wireMock.stubFor(get(urlPathEqualTo("/movieservice/v1/movieYear"))      // which request
            .withQueryParam("year", equalTo("2012"))
            .willReturn(aResponse()                                         // which answer
                    .withStatus(200)
                    .withHeader("Content-Type", "application/json")
                    .withBodyFile("movies-byYear.json")));

    var movies = moviesRestClient.retrieveMovieByYear(2012);                // the real client

    assertEquals(2, movies.size());
}
```

<a id="start-the-server"></a>
### <span style="color:hsl(154,80%,45%)">3.1 Start the server</span>

`WireMockExtension` is WireMock's own JUnit extension. Because the field is `static`, one server serves the whole class. It still **forgets all stubs and recorded requests before each test**, so tests can't influence each other.

`dynamicPort()` picks a free port. With a fixed one, two builds on the same machine would get in each other's way. The client learns the address from `wireMock.baseUrl()`:

```java
moviesRestClient = new MoviesRestClient(new WebClientConfig().moviesWebClient(
        new MoviesClientProperties(wireMock.baseUrl(), 1_000, 5)));
```

The test uses the application's own `WebClientConfig` on purpose. A `WebClient` built just for the test would leave the real timeouts and headers untested.

Call `stubFor` on the `wireMock` field, not the static `WireMock.stubFor`. The static one talks to a global default server, which is confusing as soon as there are two.

<a id="matching"></a>
### <span style="color:hsl(291,80%,62%)">3.2 Say which requests match</span>

| To match | Use |
|---|---|
| the exact path | `urlPathEqualTo("/movieservice/v1/movie/11")` |
| a path with a variable part | `urlPathTemplate("/movie/{id}")`, `urlPathMatching("/movie/[0-9]+")` |
| path and query together | `urlEqualTo("/movieName?movieName=Eternals2")` |
| one query parameter | `.withQueryParam("year", equalTo("2012"))` |
| a header | `.withHeader("Authorization", matching("Bearer .*"))` |
| the whole JSON body | `.withRequestBody(equalToJson("{…}"))` |
| one field of the JSON body | `.withRequestBody(matchingJsonPath("$.name", equalTo("Eternals")))` |
| a missing value, or a combination | `absent()`, `and(…)`, `or(…)`, `not(…)` |

There are more for cookies, basic auth, XML, binary and multipart bodies in the [request matching docs](https://wiremock.org/docs/request-matching/).

Match as exactly as you know the request. A field that the stub doesn't mention is a field the client may send wrongly.

<a id="responses"></a>
### <span style="color:hsl(206,80%,58%)">3.3 Say what comes back</span>

For a short answer there are shortcuts: `okJson("[]")`, `serverError()`, `serviceUnavailable()`. Longer JSON belongs in a file under `src/test/resources/__files/`, which `withBodyFile("all-movies.json")` reads.

Sometimes the answer has to depend on the request. For that, a body may contain **templates**:

| Template | Becomes |
|---|---|
| `{{request.path.[3]}}` | the fourth part of the path, for example the `9` in `/movieservice/v1/movie/9` |
| `{{request.query.movie_name}}` | a query parameter |
| `{{jsonPath request.body '$.name'}}` | a field of the request body |
| `{{randomValue length=2 type='NUMERIC'}}` | a random value |

`movie.json` uses the first one, so one stub can answer for every id:

```json
{ "movie_id": "{{request.path.[3]}}", "name": "Batman Begins", "year": 2005 }
```

Templates are switched on per stub, or for all stubs with `globalTemplating(true)`, as in `MoviesRestClientTest`.

Use them sparingly. A template that is subtly wrong still returns something: two files here filled `release_date` with *today's* date, and nobody noticed because no test looked at that field.

<a id="verify"></a>
### <span style="color:hsl(69,80%,45%)">3.4 Check what the client sent</span>

Often the answer already proves that the request was right, since only the right request gets it. When the answer proves nothing, ask the journal. `deleteMovieByName` is such a case, because the client writes its success message itself:

```java
moviesRestClient.deleteMovieByName("Eternals2");

wireMock.verify(exactly(1), deleteRequestedFor(urlPathEqualTo("/movieservice/v1/movieName"))
        .withQueryParam("movieName", equalTo("Eternals2")));
```

<a id="false-green"></a>
## <span style="color:hsl(344,80%,58%)">4. 🪤 <a name="h-04-when-does-a-test-pass-although-the-client-is-broken"><img src="images/icons/heading/README/04-when-does-a-test-pass-although-the-client-is-broken.svg" height="36" align="middle" alt="When does a test pass although the client is broken?"></a></span>

A stub makes it easy to write a test that can't fail. These are the traps that this project fell into, and the way out of each:

| Trap | Why the test stays green | Way out |
|---|---|---|
| Testing a 404 | WireMock also answers 404 when **nothing** matches, so a client with a wrong URL passes | `failOnUnmatchedRequests(true)`, and check the error body |
| Expecting only the client's own exception | `MoviesRestClient` wraps every failure in `MovieErrorResponseException`. A timeout test then also accepts "connection refused" | check the cause, for example `ReadTimeoutException` |
| Matching any id with `[0-9]+` | The client may send the wrong id | match the exact path, or return the id by template and check it |
| Checking an answer that is always the same | It proves that WireMock works, not that the request was right | match the request body with `equalToJson` |
| Only harmless test data | `Avengers` works in any URL. `Fast & Furious` did not | test values with `&`, `+`, `#`, `?` and `{` |

The last one was a real bug. The client put the name into the URL as plain text, so `?movieName=Fast & Furious` reached the service as the name `Fast `. The service deletes every movie whose name *contains* the text, so it could have deleted other movies too. (A blank name would match them all, so the service refuses it with a 400.) Now the name is passed as a placeholder, and `WebClient` encodes it:

```java
webClient.delete().uri("/movieservice/v1/movieName?movieName={name}", movieName)
```

To find out whether a test is any good, break the client on purpose and see whether the test notices.

<a id="faults-and-timeouts"></a>
## <span style="color:hsl(259,80%,65%)">5. 💥 <a name="h-05-how-do-you-test-failures-and-slow-answers"><img src="images/icons/heading/README/05-how-do-you-test-failures-and-slow-answers.svg" height="36" align="middle" alt="How do you test failures and slow answers?"></a></span>

This is where WireMock is most useful, because a real service rarely fails on demand. `MoviesRestClientServerErrorTest` covers four kinds of trouble:

| Trouble | Stub | What the client sees |
|---|---|---|
| The service reports an error | `serverError()`, `serviceUnavailable()` | `WebClientResponseException` with the status |
| The connection breaks | `aResponse().withFault(Fault.EMPTY_RESPONSE)` or `RANDOM_DATA_THEN_CLOSE` | `WebClientRequestException` |
| The answer comes too late | `.withFixedDelay(3_000)`, `.withUniformRandomDelay(2_000, 3_000)` | `ReadTimeoutException` as the root cause |
| Nobody listens | no stub, just a port without a server | `ConnectException` as the root cause |

A delay only tests something if the client has a timeout. This client has two, set in `application.yml`:

```java
HttpClient.create()
        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, props.connectTimeoutMs())       // to open the connection
        .responseTimeout(Duration.ofSeconds(props.responseTimeoutSeconds()));         // to wait for data
```

The second one has a surprise. **`responseTimeout` limits each pause, not the whole answer.** A service that sends a few bytes every now and then never triggers it. One of the tests shows this with `withChunkedDribbleDelay`: the body takes two seconds, the timeout is one second, and the call succeeds. A limit for the whole call needs something more, such as `.block(Duration)`.

Make the timeouts short in tests. The delay has to exceed the timeout, so with five seconds each of these tests would wait five seconds.

<a id="proxying"></a>
## <span style="color:hsl(174,80%,42%)">6. 🔀 <a name="h-06-how-do-you-mix-stubs-with-a-real-service"><img src="images/icons/heading/README/06-how-do-you-mix-stubs-with-a-real-service.svg" height="36" align="middle" alt="How do you mix stubs with a real service?"></a></span>

Sometimes you want the real service, except for one call. WireMock can pass requests on:

```java
// everything goes to the real service …
proxyMock.stubFor(any(anyUrl()).atPriority(10)
        .willReturn(aResponse().proxiedFrom("http://localhost:8081")));

// … except this movie, which doesn't exist here
proxyMock.stubFor(get(urlPathEqualTo("/movieservice/v1/movie/999")).atPriority(1)
        .willReturn(aResponse().withStatus(404).withBodyFile("404-movieid.json")));
```

The priorities make the exception win, no matter which stub was added first. In `MoviesRestClientSelectiveProxyingTest` a second WireMock plays the real service, so the test needs nothing else. It then checks in that server's journal which requests got through.

The same mechanism can **write stubs for you**. Put the standalone WireMock between a client and an existing service, and it records every call as a stub:

```bash
java -jar wiremock-standalone.jar --port 8089 --proxy-all="http://localhost:8081" --record-mappings
```

Point the client at port 8089 and use it. The stubs appear in `mappings/`, the bodies in `__files/`. That is a good start for a service you don't know well, but tidy the recorded stubs before you rely on them.

<a id="contracts"></a>
## <span style="color:hsl(114,80%,45%)">7. 🤝 <a name="h-07-how-do-you-keep-stubs-and-service-in-step"><img src="images/icons/heading/README/07-how-do-you-keep-stubs-and-service-in-step.svg" height="36" align="middle" alt="How do you keep stubs and service in step?"></a></span>

<a id="contracts-idea"></a>
### <span style="color:hsl(251,80%,65%)">7.1 The idea</span>

Suppose the service renames `name` to `title`. Its own tests are adapted and pass. The client's stubs still say `name`, so the client's tests pass too. Production breaks.

A **contract** prevents this. It is one file that describes a request and its answer, and both sides are tested against it:

- For the **service**, a test is generated from the contract. It sends the request to the real controller and compares the answer.
- For the **client**, a WireMock stub is generated from the same contract.

```mermaid
sequenceDiagram
    participant S as movies-service build
    participant R as Maven repository
    participant C as movies-client build
    S->>S: generate tests and stubs from the contracts
    S->>S: run the tests against the real controller
    Note over S: broken contract: build stops
    S->>R: stubs jar
    C->>R: fetch the stubs jar
    C->>C: start WireMock with these stubs
    C->>C: run the client's tests against it
```

If both builds are green, client and service agree on everything the contracts describe. They still know nothing about cases without a contract.

In this project the service owns the contracts. In **consumer-driven** contract testing, the client's team proposes them, usually as a pull request to the service.

<a id="contracts-contract"></a>
### <span style="color:hsl(29,80%,55%)">7.2 The contract</span>

There are three, in `movies-service/src/test/resources/contracts/movies/`: a movie that exists, one that doesn't, and creating one. This is the last (shortened):

```groovy
Contract.make {
    request {
        method POST()
        urlPath "/movieservice/v1/movie"
        headers { contentType applicationJson() }
        body(name: "Eternals", year: 2021, release_date: "2021-10-18")
    }
    response {
        status CREATED()
        headers { contentType applicationJson() }
        body(movie_id: 11, name: "Eternals", year: 2021, release_date: "2021-10-18")
        bodyMatchers {
            jsonPath('$.movie_id', byRegex(number()))   // the service chooses the id
        }
    }
}
```

`bodyMatchers` are for values that differ each time. The generated test accepts any number there, while the client's stub returns the 11. Contracts can also be written in YAML, Java or Kotlin.

<a id="contracts-producer"></a>
### <span style="color:hsl(166,80%,42%)">7.3 The service's side</span>

`spring-cloud-contract-maven-plugin` generates one test method per contract:

```java
public class MoviesTest extends ContractVerifierBase {
    @Test
    public void validate_shouldCreateMovie() throws Exception { … }
}
```

You write only the base class. `ContractVerifierBase` starts the application and points the tests at its real controllers. The build also packs the stubs into `movies-service-<version>-stubs.jar`.

> **Check that these tests really run.** By default the plugin skips its work if the contracts haven't changed, and then Maven doesn't see the generated tests at all. Every build after the first was green without them, even with a broken controller. `<incrementalContractTests>false</incrementalContractTests>` in `movies-service/pom.xml` turns that off. The build output must list `MoviesTest` with 3 tests.

Two more settings in the poms look odd and have a reason:

- The plugin's goals are listed one by one, and `.mvn/maven.config` selects Maven's older `wagon` transport. Without both, the plugin's HTTP library clashed with Maven's own on GitHub's build server (`BasicAuthCache cannot be cast to AuthCache`).
- The root `pom.xml` sets the version of Spring Cloud Contract itself, because the Spring Cloud 2025.1.3 BOM no longer includes it.

<a id="contracts-consumer"></a>
### <span style="color:hsl(304,80%,62%)">7.4 The client's side</span>

```java
@SpringBootTest
@AutoConfigureStubRunner(
        ids = "com.learnwiremock:movies-service:+:stubs",        // group:artifact:version:classifier
        stubsMode = StubRunnerProperties.StubsMode.LOCAL)
class MoviesRestClientContractIntgTest {

    @Autowired
    private StubFinder stubs;     // stubs.findStubUrl(…) tells the address
```

The **Stub Runner** fetches the stubs jar and starts a WireMock with it on a free port. `+` means the newest version. `LOCAL` takes the jar from your local Maven repository, `REMOTE` from a server such as Nexus, and `CLASSPATH` from the test's dependencies.

The test has one method per contract. The one that creates a movie is the strictest: the stub answers only if the client sends exactly the JSON of the contract.

`LOCAL` has a consequence: the client sees the stubs that were **installed** last. After changing a contract, run `mvn install`, not just `mvn verify`.

<a id="contracts-messages"></a>
### <span style="color:hsl(81,80%,42%)">7.5 Contracts for messages</span>

A contract can also describe a message, for example on Kafka or RabbitMQ. This project has none, but it would look like this:

```groovy
Contract.make {
    label 'movie_created'
    input { triggeredBy('createMovie()') }
    outputMessage {
        sentTo 'movies-events'
        body(movieId: 1, name: 'Batman Begins')
    }
}
```

The generated test calls `createMovie()` and checks that the message is sent. In the receiver's test, `StubTrigger.trigger("movie_created")` sends the same message to the listener.

<a id="comparison"></a>
## <span style="color:hsl(134,80%,45%)">8. ⚖️ <a name="h-08-wiremock-spring-cloud-contract-or-pact"><img src="images/icons/heading/README/08-wiremock-spring-cloud-contract-or-pact.svg" height="36" align="middle" alt="WireMock, Spring Cloud Contract or Pact?"></a></span>

|  | WireMock | Spring Cloud Contract | Pact |
|---|---|---|---|
| What it is | a mock server | contract testing, with WireMock for the stubs | contract testing with its own mock server |
| Who writes the expectation | the client's test | a contract file, usually kept with the service | the client's test, which generates the contract |
| Is the service checked? | no | yes, in its build | yes, in its build |
| Languages | any client that speaks HTTP | mainly JVM; Docker images for others | many |
| Messages | no | yes | yes |
| Needs | nothing | a place for the stubs jars, such as Nexus | usually a Pact Broker |

They complement each other. **WireMock shows how your client behaves when something fails; contracts show whether client and service still agree.** A contract can't describe a dropped connection, and a hand-written stub can't notice that the service has changed.

<a id="running"></a>
## <span style="color:hsl(186,80%,42%)">9. 🚀 <a name="h-09-running-the-project"><img src="images/icons/heading/README/09-running-the-project.svg" height="36" align="middle" alt="Running the project"></a></span>

| Folder | What it is |
|---|---|
| `movies-client` | the REST client and all WireMock tests |
| `movies-service` | the movies API with its contracts; keeps its data in memory |
| `movies-restful-service` | an older build of the API as ready-made jars, used by Docker Compose |

**The tests** need no Docker:

```bash
mvn install                        # both modules; the client's contract test needs the installed stubs jar
mvn test -pl movies-client         # only the client, once the service has been installed
```

**The applications:**

```bash
mvn spring-boot:run -pl movies-service     # the API on port 8081
mvn spring-boot:run -pl movies-client      # the client on port 8083
```

`docker compose up -d` starts the older API on port 8081 instead, together with Prometheus and Grafana. `insomnia-collection.json` has a request for every endpoint.

| URL | Shows |
|---|---|
| http://localhost:8081/movieservice/v1/allMovies | the movies |
| http://localhost:8081/movieservice/swagger-ui.html | the API description (only in the Docker version) |
| http://localhost:8083/actuator/health | the client's state; `/actuator/prometheus` has its metrics |
| http://localhost:9090 | Prometheus, which reads the client's metrics |
| http://localhost:3000 | Grafana (admin/admin). Add Prometheus as data source with `http://prometheus:9090`; dashboard 4701 shows the JVM |

WireMock itself can also run outside a test: as a standalone jar, as the Docker image `wiremock/wiremock`, or through Testcontainers. That is useful for clients that aren't written in Java.

**Versions (as of 2026):** Java 27, Spring Boot 4.1.2 through `super-pom` 1.2.2, WireMock 3.13.2, Spring Cloud Contract 5.0.3, JUnit 6.

<a id="logs-in-splunk"></a>
### <span style="color:hsl(100,80%,45%)">Logs in Splunk</span>

Every application writes its log to the console as text, and as JSON to its own file in the folder `logs`, for example `logs/learning-wiremock.log`. Splunk can collect these files and make them searchable. The code doesn't know about Splunk.

Splunk starts only when you accept its [General Terms](https://www.splunk.com/en_us/legal/splunk-general-terms.html). If you do, copy `.env.example` to `.env` and remove the `#` before the two settings. Then:

```bash
docker compose up -d splunk        # the first start takes a minute or two
docker compose rm -sfv splunk      # stop it and delete what it has collected
```

Open http://localhost:8000 (`admin` / `observability`), choose "Search & Reporting" and search for `index=services`, or for one application with `index=services service=learning-wiremock`. `index=services level=ERROR` shows only the errors.

Splunk reads the folder `logs` of this repo. `mvn spring-boot:run` always writes there; in all other cases, start the applications in the main folder of the repo, or set `LOG_DIR`. All `learning-*` projects use port 8000 for Splunk, so run it for one project at a time. [learning-observability](https://github.com/himnay/learning-observability#9-logs-in-splunk) explains how it works, and how it is done in production.

<a id="further-reading"></a>
## <span style="color:hsl(141,80%,45%)">10. 📚 <a name="h-10-further-reading"><img src="images/icons/heading/README/10-further-reading.svg" height="36" align="middle" alt="Further reading"></a></span>

- WireMock: [overview](https://wiremock.org/docs/overview/), [stubbing](https://wiremock.org/docs/stubbing/), [verifying](https://wiremock.org/docs/verifying/), [recording](https://wiremock.org/docs/record-playback/), [advanced usage patterns](https://medium.com/javarevisited/wiremock-advanced-usage-patterns-c394ad2e3b78)
- Spring Cloud Contract: [project page](https://spring.io/projects/spring-cloud-contract), [introduction by Baeldung](https://www.baeldung.com/spring-cloud-contract), [better integration testing by Okta](https://developer.okta.com/blog/2022/02/01/spring-cloud-contract), [consumer-driven contracts on DZone](https://dzone.com/articles/consumer-driven-contract-testing-with-spring-cloud), [stubs in Docker for other languages](https://paradigma-digital.medium.com/using-the-stubs-generated-with-spring-cloud-contract-in-docker-ce4a262841be)
