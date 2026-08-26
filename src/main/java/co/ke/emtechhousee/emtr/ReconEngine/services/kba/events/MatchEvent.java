package co.ke.emtechhousee.emtr.ReconEngine.services.kba.events;

import co.ke.emtechhousee.emtr.ReconEngine.models.Transactions;
import lombok.Getter;
import org.springframework.context.ApplicationEvent;


@Getter
public class MatchEvent extends ApplicationEvent {

    private final Transactions core;
    private final Transactions thirdParty;
    private final Long moduleTypeId;
    private final String origin; // "AUTO" or "MANUAL"

    public MatchEvent(Object source, Transactions core, Transactions thirdParty,
                      Long moduleTypeId, String origin) {
        super(source);
        this.core = core;
        this.thirdParty = thirdParty;
        this.moduleTypeId = moduleTypeId;
        this.origin = origin;
    }

}