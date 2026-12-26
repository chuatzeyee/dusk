package com.chuatzeyee.dusk.ha

/** Everything that can go wrong talking to Home Assistant, each with the sentence the screen shows. */
enum class Problem(val sentence: String) {
    NOT_SET_UP("Home Assistant is not connected yet."),
    UNREACHABLE("Home Assistant is not answering at that address. Check the address and that this phone is on the right network."),
    TIMED_OUT("Home Assistant took too long to answer."),
    CLEARTEXT_BLOCKED("This phone does not allow plain http to that address. Use an https address."),
    CERTIFICATE("The secure connection could not be trusted. Check the address and its certificate."),
    TOKEN_REFUSED("Home Assistant refused the access token. Sign in again, or make a new token."),
    TOKEN_LOST("The saved sign in can no longer be read on this phone. Sign in again."),
    SIGN_IN_AGAIN("Home Assistant has signed this phone out. Sign in again."),
    NOT_ALLOWED("This token is not allowed to do that."),
    NOT_HOME_ASSISTANT("Something answered at that address, but it is not Home Assistant."),
    BAD_ANSWER("Home Assistant sent an answer this screen could not read."),
    SERVER_TROUBLE("Home Assistant is having trouble right now."),
    CANNOT_DO("Home Assistant could not do that for this device."),
    ;

    /** Trying another address can help: nothing reached a Home Assistant that knows this token. */
    val worthAnotherAddress: Boolean
        get() = this == UNREACHABLE || this == TIMED_OUT || this == CLEARTEXT_BLOCKED || this == CERTIFICATE ||
            this == NOT_HOME_ASSISTANT || this == SERVER_TROUBLE

    /** Asking again with the same token would only be refused again (and may get this phone banned by the server). */
    val needsNewToken: Boolean get() = this == TOKEN_REFUSED || this == TOKEN_LOST || this == SIGN_IN_AGAIN
}

/** A result that is either a value or a [Problem]. No exceptions cross this type. */
sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Fail(val problem: Problem) : Outcome<Nothing>
}

inline fun <T, R> Outcome<T>.then(next: (T) -> Outcome<R>): Outcome<R> = when (this) {
    is Outcome.Ok -> next(value)
    is Outcome.Fail -> this
}
