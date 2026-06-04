package com.orderflow.task1.model;

import java.util.List;

/**
 * Represents the loaded workflow-definition.json — the set of states
 * and allowed transitions for the OrderFlow state machine.
 */
public class WorkflowDefinition {
    private List<String> states;
    private List<Transition> transitions;

    public List<String> getStates() { return states; }
    public void setStates(List<String> states) { this.states = states; }

    public List<Transition> getTransitions() { return transitions; }
    public void setTransitions(List<Transition> transitions) { this.transitions = transitions; }
}
