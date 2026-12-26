# Deploying the backend

A push to master that changes backend/ (including a merged PR) runs CI.
Open Actions → CI → the master commit → Deploy backend to EC2. For a manual
redeploy, choose Run workflow on master and tick the deploy option. PRs only
build and test. The frontend build is independent.

1. Maven verifies against a temporary MongoDB and packages the JAR.
2. The deployment job serializes releases and checks the backend tree against
   current master. Only that job can request a GitHub OIDC token. AWS trusts
   the repository's immutable master subject and sts.amazonaws.com audience.
3. A 15-minute session uploads the tested JAR to private S3 (three-day
   expiration). The job sends the commit and SHA-256 to the single EC2
   instance via the DukaanSaathi-DeployBackend Systems Manager document.
4. The EC2 role reads the object. The installer checks the digest and manifest,
   swaps the JAR and restarts dukaansaathi. Expect a brief interruption.
   A failed restart or readiness check restores the prior JAR and retries
   startup. This cannot undo database changes.
5. Check the command ID from Actions in Systems Manager → Run Command
   in Hyderabad. On EC2, /opt/dukaansaathi/release records the last healthy
   SHA and digest. Inspect the service with journalctl -u dukaansaathi.
   If a healthy build behaves incorrectly, revert the change on master.

Repository variables are AWS_DEPLOY_ROLE_ARN, AWS_INSTANCE_ID and
AWS_RELEASE_BUCKET. Production settings stay in /etc/dukaansaathi/backend.env.
The root-owned installer /usr/local/sbin/dukaansaathi-deploy is installed
separately from deploy/ec2/deploy.py (Linux line endings, mode 755).
It requires system Python with boto3 and the bucket name in
/etc/dukaansaathi/release-bucket. Changes to this trusted installer require
a separate administrator update. CI only replaces the application JAR.
