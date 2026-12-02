Logical: Machine
Id: machine

* init 0..1
* busy 0..1
* busy.working 0..1
* go 1..1

Mapping: MachineToTadpole-transition-ref
Source: Machine
Id: tadpole-transition-ref-mapping
Title: "Tadpole transition source/target reference"

* go -> "source:Machine.init"
* go -> "target:Machine.busy"
