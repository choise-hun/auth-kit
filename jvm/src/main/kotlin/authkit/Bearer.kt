package authkit

/** message에는 토큰이나 클레임 값을 넣지 않는다. */
class InvalidTokenException(message: String) : RuntimeException(message)

/** 헤더 형식만 검사하고 토큰 원문을 돌려준다. PAT 분기가 있는 앱이 쓴다. */
fun parseBearer(authHeader: String?): String {
    if (authHeader.isNullOrBlank()) {
        throw InvalidTokenException("Authorization 헤더가 누락되었습니다.")
    }
    val prefix = "Bearer "
    if (!authHeader.startsWith(prefix, ignoreCase = true)) {
        throw InvalidTokenException("Bearer 토큰 형식이 아닙니다.")
    }
    val token = authHeader.substring(prefix.length).trim()
    if (token.isEmpty()) {
        throw InvalidTokenException("인증 토큰이 비어 있습니다.")
    }
    return token
}
