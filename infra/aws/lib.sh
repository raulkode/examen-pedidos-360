# funciones comunes de los pasos (se cargan con: source ~/p360/infra/aws/lib.sh)
export AWS_DEFAULT_REGION=us-east-1
ENVF=~/p360.env
source "$ENVF"
save() { grep -v "^export $1=" "$ENVF" > "$ENVF.tmp" || true; echo "export $1='$2'" >> "$ENVF.tmp"; mv "$ENVF.tmp" "$ENVF"; source "$ENVF"; }

# mk_ud <rol>: arma ~/ud-<rol>.sh = variables + parte común + parte del rol
mk_ud() {
  {
    echo '#!/bin/bash'
    for v in BUCKET DB_HOST DB_USER DB_PASSWORD KAFKA_HOST MQ_HOST COGNITO_USER_POOL_ID RABBIT_PASSWORD KAFKAUI_PASSWORD ERLANG_COOKIE; do
      echo "$v='${!v:-}'"
    done
    cat ~/p360/infra/aws/ud-common.sh ~/p360/infra/aws/ud-"$1".sh
  } > ~/ud-"$1".sh
}

# lanzar <nombre> <tipo> <security group> <rol>
lanzar() {
  mk_ud "$4"
  local ami
  ami=$(aws ssm get-parameter --name /aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-x86_64 --query Parameter.Value --output text)
  aws ec2 run-instances --image-id "$ami" --instance-type "$2" --security-group-ids "$3" \
    --iam-instance-profile Name=LabInstanceProfile --user-data file://$HOME/ud-"$4".sh \
    --block-device-mappings 'DeviceName=/dev/xvda,Ebs={VolumeSize=30,VolumeType=gp3}' \
    --tag-specifications "ResourceType=instance,Tags=[{Key=Name,Value=$1}]" \
    --query 'Instances[0].InstanceId' --output text
}
ip_de() { aws ec2 describe-instances --instance-ids "$1" --query "Reservations[0].Instances[0].$2" --output text; }
