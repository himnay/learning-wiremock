package com.learnwiremock.movies.controller;

import com.learnwiremock.movies.domain.Movie;
import com.learnwiremock.movies.service.MovieService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequiredArgsConstructor
@RequestMapping("/movieservice/v1")
public class MovieController {

    private final MovieService movieService;

    @GetMapping("/allMovies")
    public List<Movie> getAllMovies() {
        return movieService.getAllMovies();
    }

    @GetMapping("/movie/{id}")
    public Movie getMovieById(@PathVariable Long id) {
        return movieService.getById(id);
    }

    @GetMapping("/movieName")
    public List<Movie> getMoviesByName(@RequestParam("movie_name") String movieName) {
        return movieService.getByName(movieName);
    }

    @GetMapping("/movieYear")
    public List<Movie> getMoviesByYear(@RequestParam Integer year) {
        return movieService.getByYear(year);
    }

    /** Adds movie. */
    @PostMapping("/movie")
    @ResponseStatus(HttpStatus.CREATED)
    public Movie addMovie(@RequestBody @Valid Movie movie) {
        return movieService.addMovie(movie);
    }

    /** Updates movie. */
    @PutMapping("/movie/{id}")
    public Movie updateMovie(@PathVariable Long id, @RequestBody Movie movie) {
        return movieService.updateMovie(id, movie);
    }

    /** Deletes movie by id. */
    @DeleteMapping("/movie/{id}")
    public String deleteMovieById(@PathVariable Long id) {
        return movieService.deleteById(id);
    }

    /** Deletes every movie whose name contains the text. A blank text would match them all. */
    @DeleteMapping("/movieName")
    public String deleteMovieByName(@RequestParam @NotBlank String movieName) {
        return movieService.deleteByName(movieName);
    }
}
