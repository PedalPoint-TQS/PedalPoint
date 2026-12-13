package tqs.ua.pedalpoint.backend.bike;

import static org.assertj.core.api.Assertions.assertThat;

import app.getxray.xray.junit.customjunitxml.annotations.Requirement;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

/** PDP-470: an e-bike changed by two requests at the same time gives 409 to the one that lost. */
class ConcurrentChangeExceptionHandlerTest {

    @Requirement("PDP-470")
    @Test
    void aConcurrentChangeIsAConflictThatCanBeSentAgain() {
        ProblemDetail problem = new ConcurrentChangeExceptionHandler()
                .changedMeanwhile(new ObjectOptimisticLockingFailureException(Bike.class, 1L));

        assertThat(problem.getStatus()).isEqualTo(HttpStatus.CONFLICT.value());
        assertThat(problem.getDetail()).isEqualTo("The e-bike was changed at the same time. Please try again");
    }
}
