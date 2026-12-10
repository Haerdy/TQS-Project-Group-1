package com.tahelaev.e2e.steps;

import com.tahelaev.e2e.pages.SignInPage;
import com.tahelaev.e2e.support.Persona;
import com.tahelaev.e2e.support.World;
import io.cucumber.java.en.Given;

public class SignInSteps {

    @Given("I am signed in as {string}")
    public void iAmSignedInAs(String persona) {
        new SignInPage(World.page()).signInAs(Persona.named(persona));
    }
}
