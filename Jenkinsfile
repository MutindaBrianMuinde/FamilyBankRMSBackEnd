pipeline {
    agent any
    tools {
        jdk 'Java-21'  // This references the JDK configured in Jenkins
    }
    stages {
        stage('Clone repo') {
            steps {
                checkout scmGit(branches: [[name: '*/main']], extensions: [], userRemoteConfigs: [[credentialsId: 'EMTECH2018', url: 'https://github.com/emt-integrations-team-gmail-com/fam-recon-master-backend.git']])
            }
        }

        stage('Clean Project') {
            steps {
                script {
                    sh './gradlew clean'
                }
            }
        }

        stage('Application build stage'){
            steps{
                script{
                    sh './gradlew build -x test'
                }
            }
        }

       
       stage('Send build to server'){
            steps{
              script{

		  sh 'scp build/libs/emt-recon-server.jar recon@172.16.0.22:/home/recon/apps/recon-master-fams/deploymentfiles'
	      }  
                         
            }
       }

       stage('Deployment Stage'){
            steps{
              script{
             
                  sh 'ansible-playbook -i /var/lib/jenkins/ci-files/recon/onprem/backend/inventory /var/lib/jenkins/ci-files/recon/onprem/backend/deployment.yml'
	      
              }
           
	    }
       }
            
    }

    post {
        always {
            cleanWs()
        }
    }
}
