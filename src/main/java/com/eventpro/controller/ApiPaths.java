package com.eventpro.controller;

public final class ApiPaths {
    public static final String V1 = "/api/v1";
    public static final String AUTH = ApiPaths.V1 + "/auth";
    public static final String ADMIN = ApiPaths.V1 + "/admin";
    public static final String EVENTS = ApiPaths.V1 + "/events";
    public static final String TICKET_CATEGORIES = ApiPaths.V1 + "/ticket-categories";
    public static final String ORGANIZER_ME = ApiPaths.V1 + "/organizers/me";
    public static final String CLIENT_ME = ApiPaths.V1 + "/clients/me";
    public static final String RESERVATIONS = ApiPaths.V1 + "/reservations";
    public static final String CHECK_IN = ApiPaths.V1 + "/check-in";

    private ApiPaths() {
    }
}
