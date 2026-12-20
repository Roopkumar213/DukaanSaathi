# AWS learning roadmap

Develop and test locally, then validate the same commit in a disposable AWS
development environment using synthetic data. Phase 0 creates no AWS resources.

1. Learn branches/reviews and CI through the GitHub build/test workflow.
2. Merge configuration cleanup: explicit local/test/cloud settings, required
   production configuration, private documents, allowed origins and HTTPS/WSS.
3. Infrastructure PR: choose region, budget and architecture. Compare a small
   EC2/container learning environment with managed containers before choosing.
   Define infrastructure as code, durable database/uploads and teardown steps.
4. Manually deploy development: check health, register, stock, sale, repayment,
   persistence after restart and voice WebSockets.
5. CD PR: deploy immutable artifacts from merged commits using GitHub OIDC.
   Scope role trust to this repository and approved branch/environment. Do not
   give deployment credentials to PR builds or store long-lived AWS keys.
6. Promote the tested artifact through an approved release environment; verify
   rollback, monitoring and backup restoration before using real business data.

Record commit SHA, environment and smoke-test results. Cloud testing supplements
local tests. Optionally reproduce the pipeline using CodePipeline/CodeBuild
later as a separate AWS learning exercise.

Before provisioning, choose AWS account, region, monthly budget, domain/HTTPS,
hosting, database, uploads, log retention and cleanup ownership. Estimate costs
and configure budget alerts. This document does not quote costs or provision
resources. Historical Python Lambda infrastructure is not interchangeable with
the Java backend and its long-lived voice WebSockets.

References:
- https://docs.github.com/en/actions/tutorials/build-and-test-code/java-with-maven
- https://docs.github.com/en/actions/how-tos/secure-your-work/security-harden-deployments/oidc-in-aws
