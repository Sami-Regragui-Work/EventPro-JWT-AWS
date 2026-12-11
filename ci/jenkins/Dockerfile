# Only used when eventpro-jenkins:lts is absent locally.
# Reproduces the cached image: same base, plugins baked, config mounted at runtime.
FROM jenkins/jenkins:lts-jdk21

COPY plugins.txt /usr/share/jenkins/ref/plugins.txt
RUN jenkins-plugin-cli --plugin-file /usr/share/jenkins/ref/plugins.txt

USER root
# Static client only: no daemon, talks to the mounted /var/run/docker.sock.
RUN curl -fsSL https://download.docker.com/linux/static/stable/x86_64/docker-29.10.1.tgz \
       | tar -xz --strip-components=1 -C /usr/local/bin docker/docker

USER jenkins