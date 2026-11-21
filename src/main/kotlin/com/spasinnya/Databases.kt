package com.spasinnya

import com.spasinnya.data.repository.BookDataRepository
import com.spasinnya.data.repository.ExposedOtpRepository
import com.spasinnya.data.repository.LessonDataRepository
import com.spasinnya.data.repository.PurchaseDataRepository
import com.spasinnya.data.repository.EntitlementDataRepository
import com.spasinnya.data.service.purchase.PurchaseVerificationConfig
import com.spasinnya.data.service.purchase.GooglePlayPurchases
import com.spasinnya.domain.port.StorePurchaseVerifier
import com.spasinnya.domain.model.purchase.StorePlatform
import com.spasinnya.domain.exception.PurchaseException
import com.spasinnya.domain.exception.PurchaseError
import com.spasinnya.presentation.routes.purchaseRoutes
import com.spasinnya.data.repository.RefreshTokenDataRepository
import com.spasinnya.data.repository.UserAnswerDataRepository
import com.spasinnya.data.repository.UserDataRepository
import com.spasinnya.data.repository.WeekDataRepository
import com.spasinnya.data.repository.database.db.buildHikariFromEnv
import com.spasinnya.data.repository.database.db.connectAndMigrate
import com.spasinnya.data.repository.database.db.connectFlyway
import com.spasinnya.data.service.ExposedTransactionRunner
import com.spasinnya.data.service.JwtServiceImpl
import com.spasinnya.data.service.security.BcryptPasswordHasher
import com.spasinnya.data.service.security.BrevoEmailSender
import com.spasinnya.data.service.security.OtpGenerator
import com.spasinnya.domain.port.EmailSender
import com.spasinnya.domain.port.OtpHasher
import com.spasinnya.domain.port.PasswordHasher
import com.spasinnya.domain.port.TokenService
import com.spasinnya.domain.repository.BookRepository
import com.spasinnya.domain.repository.PurchaseRepository
import com.spasinnya.domain.repository.RefreshTokenRepository
import com.spasinnya.domain.repository.UserAnswerRepository
import com.spasinnya.domain.repository.UserRepository
import com.spasinnya.domain.repository.WeekRepository
import com.spasinnya.domain.usecase.*
import com.spasinnya.presentation.helper.LanguageFromHeaders
import com.spasinnya.presentation.routes.authRoutes
import com.spasinnya.presentation.routes.bookRoutes
import com.spasinnya.presentation.routes.homeworkRoutes
import com.spasinnya.presentation.routes.lessonsRoutes
import com.spasinnya.presentation.routes.userRoutes
import com.spasinnya.presentation.routes.weekRoutes
import io.ktor.client.HttpClient
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.application.*
import io.ktor.server.auth.*
import io.ktor.server.plugins.openapi.*
import io.ktor.server.plugins.swagger.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.json.Json
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

@OptIn(ExperimentalTime::class)
fun Application.configureDatabases() {
    val dataSource = buildHikariFromEnv()
    connectFlyway(dataSource)
    val database = connectAndMigrate(dataSource)

    Bootstrap.runSeedAllBooksFromClasspath()

    val passwordHasher: PasswordHasher = BcryptPasswordHasher()

    val userRepository: UserRepository = UserDataRepository(database)
    configureSecurity(userRepository)
    val refreshRepository: RefreshTokenRepository = RefreshTokenDataRepository(database)
    val bookRepository: BookRepository = BookDataRepository(database)
    val purchaseRepository: PurchaseRepository = PurchaseDataRepository(database)
    val entitlementRepository = EntitlementDataRepository(database)
    val appleVerifier = PurchaseVerificationConfig.createVerifier()
    val googlePurchases = GooglePlayPurchases.configure(this, database)
    val purchaseVerifier = StorePurchaseVerifier { proof ->
        when (proof.platform) {
            StorePlatform.IOS -> appleVerifier.verify(proof)
            StorePlatform.ANDROID -> googlePurchases?.verifier?.verify(proof)
                ?: throw PurchaseException(PurchaseError.VERIFICATION_UNAVAILABLE)
        }
    }
    val weekRepository: WeekRepository = WeekDataRepository(database)
    val lessonRepository = LessonDataRepository(database)
    val userAnswerRepository: UserAnswerRepository = UserAnswerDataRepository(database)
    val otpRepository = ExposedOtpRepository()

    val jwtService: TokenService = JwtServiceImpl()
    /*val emailSender: EmailSender = HttpEmailSender(
        client = buildHttpClient(),
        apiBaseUrl = System.getenv("EMAIL_API_BASE_URL"),
        apiKey = System.getenv("EMAIL_API_KEY"),
        fromEmail = System.getenv("EMAIL_FROM_ADDRESS")
    )*/
    val key = System.getenv("BREVO_API_KEY")?.trim().orEmpty()
    require(key.isNotEmpty()) { "BREVO_API_KEY is empty" }

    val brevoSender: EmailSender = BrevoEmailSender(
        client = buildHttpClient(),
        apiKey = key,
        fromEmail = System.getenv("EMAIL_FROM")
    )

    /*val verifyOtp = VerifyOtpUseCase(
        users = userRepository,
        refresh = refreshRepository,
        tokens = jwtService
    )*/
    val requestOtpUseCase = RequestOtpUseCase(
        otps = otpRepository,
        hasher = OtpHasher(pepper = System.getenv("OTP_PEPPER")),
        generator = OtpGenerator(),
        emailSender = brevoSender,
        clock = { Clock.System.now() }
    )
    val verifyEmailOtp = VerifyEmailOtpUseCase(
        users = userRepository,
        refresh = refreshRepository,
        tokens = jwtService,
        otps = otpRepository,
        hasher = OtpHasher(pepper = System.getenv("OTP_PEPPER")),
        clock = { Clock.System.now() },
    )
    val register = RegisterUserUseCase(
        users = userRepository,
        hasher = passwordHasher,
        tx = ExposedTransactionRunner()
    )
    val refreshSession = RefreshSessionUseCase(
        users = userRepository,
        refreshRepo = refreshRepository,
        tokens = jwtService
    )
    val login = LoginUserUseCase(
        users = userRepository,
        refreshRepo = refreshRepository,
        hasher = passwordHasher,
        tokens = jwtService
    )
    val logout = LogoutUseCase(refreshRepo = refreshRepository, tokens = jwtService)
    val resetPassword = ResetPasswordUseCase(
        users = userRepository,
        otps = otpRepository,
        otpHasher = OtpHasher(pepper = System.getenv("OTP_PEPPER")),
        passwordHasher = passwordHasher,
        clock = { Clock.System.now() }
    )

    val profileUseCase = GetUserProfileUseCase(userRepository = userRepository)
    val updateUserProfileUseCase = UpdateUserProfileUseCase(
        profiles = userRepository,
        tx = ExposedTransactionRunner()
    )

    val getBooksUseCase = GetBooksUseCase(
        bookRepository = bookRepository
    )

    val submitPurchase = SubmitPurchaseUseCase(purchaseVerifier, purchaseRepository) { googlePurchases?.finish(it) }
    val getEntitlements = GetEntitlementsUseCase(entitlementRepository)

    val getWeeksUseCase = GetWeeksUseCase(weekRepository = weekRepository)

    val getLessonsByWeekIdUseCase = GetLessonsByWeekIdUseCase(lessonRepository = lessonRepository)

    val saveHomeworkAnswersUseCase = SaveHomeworkAnswersUseCase(userAnswerRepository = userAnswerRepository)
    val getHomeworkAnswersUseCase = GetHomeworkAnswersUseCase(userAnswerRepository = userAnswerRepository)
    val getLessonsWithAnswersUseCase = GetLessonsWithAnswersUseCase(userAnswerRepository = userAnswerRepository)
    val getBookHomeworkStatusUseCase = GetBookHomeworkStatusUseCase(userAnswerRepository = userAnswerRepository)
    val getAllBooksHomeworkStatusUseCase = GetAllBooksHomeworkStatusUseCase(userAnswerRepository = userAnswerRepository)

    routing {
        authRoutes(
            registerUser = register,
            requestOtpUseCase = requestOtpUseCase,
            verifyOtp = verifyEmailOtp,
            loginUser = login,
            refreshSession = refreshSession,
            logout = logout,
            resetPassword = resetPassword,
            clock = { Clock.System.now() }
        )
        authenticate("auth-jwt") {
            install(LanguageFromHeaders) {
                headerName = "X-Language"
                defaultLanguage = "en"
                useAcceptLanguageFallback = true
            }
            userRoutes(
                getUserProfileUseCase = profileUseCase,
                updateUserProfileUseCase = updateUserProfileUseCase,
                deleteAccountUseCase = DeleteAccountUseCase(userRepository)
            )
            bookRoutes(
                getBooksUseCase = getBooksUseCase
            )
            purchaseRoutes(submitPurchase, getEntitlements, androidBillingEnabled = googlePurchases != null)
            weekRoutes(getWeeksUseCase = getWeeksUseCase)
            lessonsRoutes(getLessonsByWeekIdUseCase = getLessonsByWeekIdUseCase)
            homeworkRoutes(
                saveHomeworkAnswersUseCase = saveHomeworkAnswersUseCase,
                getHomeworkAnswersUseCase = getHomeworkAnswersUseCase,
                getLessonsWithAnswersUseCase = getLessonsWithAnswersUseCase,
                getBookHomeworkStatusUseCase = getBookHomeworkStatusUseCase,
                getAllBooksHomeworkStatusUseCase = getAllBooksHomeworkStatusUseCase
            )
        }
    }

    routing {
        openAPI(path="openapi")
        swaggerUI(path = "swagger", swaggerFile = "openapi/documentation.yaml")
    }

    routing {
        get("/health") {
            call.respondText("ok")
        }
    }
}

fun buildHttpClient(): HttpClient =
    HttpClient(CIO) {
        install(ContentNegotiation) {
            json(
                Json {
                    ignoreUnknownKeys = true
                    explicitNulls = false
                }
            )
        }
    }
