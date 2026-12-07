package com.platform.supply.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.lifecycle.Startables;
import org.testcontainers.postgresql.PostgreSQLContainer;

final class TestContainers {

    static final String AWS_REGION = "us-east-1";
    static final String AWS_ACCESS_KEY = "test";
    static final String AWS_SECRET_KEY = "test";

    private static final int MOTO_PORT = 5000;

    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:17");

    static final GenericContainer<?> MOTO = new GenericContainer<>("motoserver/moto:5.2.7")
            .withExposedPorts(MOTO_PORT)
            .waitingFor(Wait.forHttp("/moto-api/").forPort(MOTO_PORT).forStatusCode(200));

    static {
        Startables.deepStart(POSTGRES, MOTO).join();
    }

    private TestContainers() {
    }

    static String motoEndpoint() {
        return "http://" + MOTO.getHost() + ":" + MOTO.getMappedPort(MOTO_PORT);
    }
}
