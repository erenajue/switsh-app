package com.switsh.app.domains.accounting

class AccountingApiException(
    val httpStatus: Int,
    val apiError: AccountingApiError? = null,
    message: String? = null,
) : RuntimeException(message ?: apiError?.message ?: "HTTP $httpStatus")
