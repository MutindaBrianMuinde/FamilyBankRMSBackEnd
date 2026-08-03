package co.ke.emtechhousee.emtr.Audit.service;

import lombok.Value;

@Value
public class ActorContext {
    String email;
    String role;
    public static final ActorContext SYSTEM = new ActorContext("SYSTEM", "SYSTEM");
}
