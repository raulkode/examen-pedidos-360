# ---- parte común del user-data (se ejecuta como root al crear la EC2). Log: /var/log/p360-init.log ----
exec > >(tee -a /var/log/p360-init.log) 2>&1
set -x
export HOME=/root
dnf install -y docker unzip
systemctl enable --now docker
mkdir -p /usr/local/lib/docker/cli-plugins
curl -fsSL https://github.com/docker/compose/releases/download/v2.29.7/docker-compose-linux-x86_64 -o /usr/local/lib/docker/cli-plugins/docker-compose
chmod +x /usr/local/lib/docker/cli-plugins/docker-compose
mkdir -p /opt/p360 && cd /opt/p360
aws s3 cp "s3://$BUCKET/despliegue.zip" . --region us-east-1
unzip -qo despliegue.zip
TOKEN=$(curl -sX PUT http://169.254.169.254/latest/api/token -H 'X-aws-ec2-metadata-token-ttl-seconds: 300')
IP_PRIVADA=$(curl -s -H "X-aws-ec2-metadata-token: $TOKEN" http://169.254.169.254/latest/meta-data/local-ipv4)
