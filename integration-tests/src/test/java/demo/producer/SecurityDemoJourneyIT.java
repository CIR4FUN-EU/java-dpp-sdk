package demo.producer;

import org.junit.jupiter.api.Test;

/** Opt-in live journey against the locally running secure-demo stack. */
class SecurityDemoJourneyIT {
    @Test
    void authenticatesAndExercisesTheSecureRepository() {
        new SecurityDemoRunner().run();
    }
}
