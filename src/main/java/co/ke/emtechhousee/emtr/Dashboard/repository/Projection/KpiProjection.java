package co.ke.emtechhousee.emtr.Dashboard.repository.Projection;

public interface KpiProjection {
    long getTotalTransactions();
    long getMatched();
    long getExceptions();
    long getReversals();
}
