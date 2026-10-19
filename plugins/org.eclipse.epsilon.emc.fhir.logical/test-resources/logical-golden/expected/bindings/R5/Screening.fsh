Logical: Screening
Id: screening

* outcome 1..1 CodeableConcept "Outcome"
* outcome from http://example.org/ValueSet/outcome (required)
* method 0..1 CodeableConcept "Method"
* method from http://example.org/ValueSet/method (extensible)
* site 0..* Coding "Site"
* site from http://example.org/ValueSet/site (preferred)
* reason 0..1 CodeableConcept "Reason"
* reason from http://example.org/ValueSet/reason (example)
* comment 0..1 string "Comment"
