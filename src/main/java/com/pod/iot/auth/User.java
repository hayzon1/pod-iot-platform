package com.pod.iot.auth;

record User(long id, String email, String passwordHash, Role role) {
}
