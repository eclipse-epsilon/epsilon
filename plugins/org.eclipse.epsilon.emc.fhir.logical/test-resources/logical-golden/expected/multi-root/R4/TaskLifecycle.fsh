Logical: TaskLifecycle
Id: taskLifecycle
Title: "TaskLifecycle"
Description: "Tadpole-style state machine: every state and transition is its own root, no wrapper element"

* init 0..1
* open 0..1 BackboneElement
* open.waiting 0..1
* open.running 0..1
* done 0..1
* cancelled 0..1
* start 1..1 BackboneElement
* cancel 1..1 BackboneElement

Mapping: TaskLifecycleToTadpole-transition-ref
Source: TaskLifecycle
Id: tadpole-transition-ref-mapping
Title: "Tadpole transition source/target reference"

* start -> "source:TaskLifecycle.init"
* start -> "target:TaskLifecycle.open"
* cancel -> "source:TaskLifecycle.open"
* cancel -> "target:TaskLifecycle.cancelled"
