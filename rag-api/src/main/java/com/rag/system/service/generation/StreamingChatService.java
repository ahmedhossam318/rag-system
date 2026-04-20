package com.rag.system.service.generation;

import dev.langchain4j.model.StreamingResponseHandler;
import dev.langchain4j.model.chat.StreamingChatLanguageModel;
import dev.langchain4j.model.output.Response;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.UserMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;

/**
 * SSE token-streaming service for POST /api/v1/chat/stream.
 *
 * Phase 4 implementation.
 *
 * Uses LangChain4j's StreamingChatLanguageModel to receive tokens as they are
 * generated and push them as Server-Sent Events to the client.
 *
 * To enable:
 *  1. Add StreamingChatLanguageModel bean to LangChain4jConfig
 *  2. Add the streaming endpoint to ChatController
 *  3. Configure langchain4j.open-ai.streaming-chat-model in application.yml
 *
 * Phase 1: this class is a stub — streaming endpoint not wired yet.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StreamingChatService {

    private final StreamingChatLanguageModel streamingChatLanguageModel;

    /**
     * Stream an answer token-by-token as Server-Sent Events.
     *
     * @param sessionId conversation memory key
     * @param message   user question (with context already injected by caller)
     * @return Flux of SSE events: "token" events for each token, "done" on completion
     */
    public Flux<ServerSentEvent<String>> stream(String sessionId, String message) {
        return Flux.create(sink -> {
            streamingChatLanguageModel.generate(
                    UserMessage.from(message),
                    new StreamingResponseHandler<AiMessage>() {
                        @Override
                        public void onNext(String token) {
                            sink.next(ServerSentEvent.<String>builder()
                                    .event("token")
                                    .data(token)
                                    .build());
                        }

                        @Override
                        public void onComplete(Response<AiMessage> response) {
                            sink.next(ServerSentEvent.<String>builder()
                                    .event("done")
                                    .data("[DONE]")
                                    .build());
                            sink.complete();
                            log.debug("Streaming complete — session={}", sessionId);
                        }

                        @Override
                        public void onError(Throwable error) {
                            log.error("Streaming error — session={}", sessionId, error);
                            sink.error(error);
                        }
                    });
        }, FluxSink.OverflowStrategy.BUFFER);
    }
}
