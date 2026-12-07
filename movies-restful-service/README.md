# <span style="color:hsl(249,80%,58%)">Movies RestFul WebService</span>

<a id="how-to-run-the-app"></a>
## <span style="color:hsl(27,80%,58%)"><a name="h-00-how-to-run-the-app"><img src="images/icons/heading/README/00-how-to-run-the-app.svg" height="36" align="middle" alt="How to Run the app?"></a></span>

- Two builds of the same service (Spring Boot 2.1, in-memory H2): `movies-restful-service-java8.jar` needs
  Java 8 or higher, `movies-restful-service-beyond-java8.jar` Java 11 or higher. `docker compose up -d` in
  the repo root runs the latter on Java 27.

```
java -jar movies-restful-service-beyond-java8.jar
```

<a id="swagger-link"></a>
## <span style="color:hsl(164,80%,58%)"><a name="h-00-swagger-link"><img src="images/icons/heading/README/00-swagger-link.svg" height="36" align="middle" alt="Swagger Link"></a></span>

The below link will launch the swagger of the movies-restful-web-service.

http://localhost:8081/movieservice/swagger-ui.html#/
