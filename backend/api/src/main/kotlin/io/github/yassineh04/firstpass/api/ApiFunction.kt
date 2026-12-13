package io.github.yassineh04.firstpass.api

import com.amazonaws.serverless.proxy.model.AwsProxyResponse
import com.amazonaws.serverless.proxy.model.HttpApiV2ProxyRequest
import com.amazonaws.serverless.proxy.spring.SpringBootLambdaContainerHandler
import com.amazonaws.services.lambda.runtime.Context
import com.amazonaws.services.lambda.runtime.RequestStreamHandler
import java.io.InputStream
import java.io.OutputStream

/** The Spring profile of the API in Lambda: application-lambda.properties and LambdaConfiguration. */
const val LAMBDA_PROFILE = "lambda"

/**
 * The entry point of the API in Lambda, behind a function URL (ADR 0020). The adapter turns each
 * event into a servlet request for Spring MVC, without a web server, and the answer back into the
 * function URL format. Spring starts when the class loads, during SnapStart's initialization: the
 * snapshot holds a ready application, and no secret, since those are read on first use.
 */
class ApiFunction : RequestStreamHandler {
    override fun handleRequest(
        input: InputStream,
        output: OutputStream,
        context: Context?,
    ) {
        handler.proxyStream(input, output, context)
    }

    private companion object {
        val handler: SpringBootLambdaContainerHandler<HttpApiV2ProxyRequest, AwsProxyResponse> =
            SpringBootLambdaContainerHandler.getHttpApiV2ProxyHandler(ApiApplication::class.java, LAMBDA_PROFILE)
    }
}
