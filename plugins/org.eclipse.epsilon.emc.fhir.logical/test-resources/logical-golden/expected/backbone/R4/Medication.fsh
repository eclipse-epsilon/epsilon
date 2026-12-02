Logical: Medication
Id: medication
Title: "Medication Order"
Description: "Three levels of backbone nesting"

* name 1..1 string "Name"
* dose 0..* BackboneElement "Dose"
* dose.amount 1..1 Quantity "Amount"
* dose.timing 0..1 BackboneElement
* note 0..* string "Note"
