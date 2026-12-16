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

    <R> Result<R, E> map(Function<? super T, ? extends R> mapper);

    record Success<T, E>(T value) implements Result<T, E> {
        public Success {
            Objects.requireNonNull(value, "value");
        }

        @Override
        public boolean isSuccess() {
            return true;
        }

        @Override
        public <R> Result<R, E> map(Function<? super T, ? extends R> mapper) {
            Objects.requireNonNull(mapper, "mapper");
            return Result.success(mapper.apply(value));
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

        @Override
        public <R> Result<R, E> map(Function<? super T, ? extends R> mapper) {
            Objects.requireNonNull(mapper, "mapper");
            return Result.failure(error);
        }
    }
}
