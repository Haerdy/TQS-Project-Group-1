package com.tahelaev.tahelaev.acceptance;

import com.tahelaev.tahelaev.TahelaevApplication;
import io.cucumber.spring.CucumberContextConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;

/**
<<<<<<< HEAD
 * Single Spring context shared by Cucumber step definitions.
=======
 * Single Spring context shared by every Cucumber step class.
 * Cucumber allows only one @CucumberContextConfiguration in the glue path.
>>>>>>> origin/dev
 */
@CucumberContextConfiguration
@SpringBootTest(classes = TahelaevApplication.class)
@AutoConfigureMockMvc
public class CucumberSpringConfiguration {
}
