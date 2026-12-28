package com.douglas.riggs.importer;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;

/**
 * Runs an import when the app is started with {@code --import.source=<code>}, then exits.
 * Does nothing in a normal start, so the web app never imports by accident.
 *
 * <pre>
 * mvn spring-boot:run -Dspring-boot.run.arguments="--import.source=themealdb --spring.main.web-application-type=none"
 * </pre>
 *
 * The process exit code is 1 if any recipe failed, 0 otherwise.
 */
@Component
@ConditionalOnProperty("import.source")
class ImportRunner implements ApplicationRunner {

    private final List<RecipeSource> sources;
    private final RecipeImportService service;
    private final ConfigurableApplicationContext context;
    private final String requested;

    ImportRunner(List<RecipeSource> sources, RecipeImportService service, ConfigurableApplicationContext context,
            @Value("${import.source}") String requested) {
        this.sources = sources;
        this.service = service;
        this.context = context;
        this.requested = requested;
    }

    @Override
    public void run(ApplicationArguments args) {
        RecipeSource source = sources.stream()
                .filter(s -> s.code().equalsIgnoreCase(requested))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown import source '" + requested
                        + "'. Available: " + sources.stream().map(RecipeSource::code).toList()));

        ImportReport report = service.run(source);
        int exitCode = report.failed() > 0 ? 1 : 0;
        System.exit(SpringApplication.exit(context, () -> exitCode));
    }
}
