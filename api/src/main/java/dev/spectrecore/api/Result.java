package dev.spectrecore.api;

import java.util.Objects;
import java.util.function.Function;

/** A value that is either a success or a typed failure. */
public sealed interface Result<T, E> permits Result.Success, Result.Failure {
    static <T, E> Result<T, E> success(T value) {
        return new Success<>(Objects.requireNonNull(value, "value"));
    }

    static <T, E> Result<T, E> failure(E error) {
        return new Failure<>(Objects.requireNonNull(error, "error"));
    }

    boolean isSuccess();

    @SuppressWarnings("unchecked")
    default <R> Result<R, E> map(Function<? super T, ? extends R> mapper) {
        Objects.requireNonNull(mapper, "mapper");
        if (this instanceof Success<?, ?> success) {
            T value = (T) success.value();
            return Result.success(mapper.apply(value));
        }
        Failure<?, ?> failure = (Failure<?, ?>) this;
        return Result.failure((E) failure.error());
    }

    record Success<T, E>(T value) implements Result<T, E> {
        public Success {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public boolean isSuccess() {
            return true;
        }
    }

    record Failure<T, E>(E error) implements Result<T, E> {
        public Failure {
            Objects.requireNonNull(error, "error");
        }

        @Override
        public boolean isSuccess() {
            return false;
        }
    }
}
