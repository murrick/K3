# KANGER Core 3.7.2

Failed compilation, unsuccessful queries, rejected assertions and duplicate
registrations now reclaim provisional existential declarations when the native
transaction closes. They preserve canonical Rule IDs and live declarations and
witnesses in sibling transactions. The fix applies while the outer transaction
remains open, including in memory and DUMB.

The DUMB format remains 0x0104, as in 3.7.1.

Unpack the distribution and run `java -jar kanger-core-3.7.2.jar -S`.
`SOURCE_COMMIT` identifies the build source. Verify the distribution with
`SHA256SUMS`.
