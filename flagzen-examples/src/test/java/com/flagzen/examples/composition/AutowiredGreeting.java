package com.flagzen.examples.composition;

import com.flagzen.DefaultVariant;
import org.springframework.beans.factory.annotation.Autowired;

@DefaultVariant(of = Greeting.class)
public class AutowiredGreeting implements Greeting {

    @Autowired(required = false)
    private PaymentGateway gateway;

    @Override
    public String greet() {
        return gateway == null ? "not injected" : "injected";
    }
}
