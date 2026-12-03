import java.time.OffsetDateTime;

record Transaction(OffsetDateTime time, String threadName, String operation,
                   Integer sourceId, Integer targetId, long amount, String rejectionReason) {

    String toLogLine() {
        return "%s | поток=%s | операция=%s | счёт=%s | получатель=%s | сумма=%d коп. | результат=%s | причина=%s"
                .formatted(time, threadName, operation, sourceId == null ? "—" : sourceId,
                        targetId == null ? "—" : targetId, amount,
                        rejectionReason == null ? "выполнена" : "отклонена",
                        rejectionReason == null ? "—" : rejectionReason);
    }
}
