package tqs.ua.pedalpoint.backend.trip;

import java.util.ArrayList;
import java.util.List;

import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * PDP-470: a transaction manager for unit tests, without a database. While a transaction is open,
 * {@link TransactionSynchronizationManager#isActualTransactionActive()} is true, as with the real one, so a test can
 * check what is called inside or outside a transaction. It also records how each transaction ended.
 */
class FakeTransactionManager implements PlatformTransactionManager {

    private final List<String> outcomes = new ArrayList<>();

    @Override
    public TransactionStatus getTransaction(TransactionDefinition definition) {
        TransactionSynchronizationManager.setActualTransactionActive(true);
        return new SimpleTransactionStatus();
    }

    @Override
    public void commit(TransactionStatus status) {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        outcomes.add("commit");
    }

    @Override
    public void rollback(TransactionStatus status) {
        TransactionSynchronizationManager.setActualTransactionActive(false);
        outcomes.add("rollback");
    }

    /** "commit" or "rollback" for each transaction, in order. */
    List<String> outcomes() {
        return outcomes;
    }

    static boolean inTransaction() {
        return TransactionSynchronizationManager.isActualTransactionActive();
    }
}
