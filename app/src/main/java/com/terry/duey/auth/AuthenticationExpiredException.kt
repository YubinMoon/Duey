package com.terry.duey.auth

class AuthenticationExpiredException(message: String = "Login has expired.") : IllegalStateException(message)
