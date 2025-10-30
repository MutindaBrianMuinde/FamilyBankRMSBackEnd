#!/bin/bash
#first install python and ghostscript. These packages are important to run the python scripts
# if [[ "$(cat /etc/os-release | grep ID )" == *"ubuntu"* ]]
# then
  sudo apt update
  sudo apt install python3 ghostscript python3-tk python3-pip
# else
#   sudo yum update
#   sudo yum install python3 python3-pip install ghostscript python3-tk
# fi

#install the required python packages
# pip install "camelot-py[base]"
# pip install pandas

#create the necessary directories
mkdir -p resources
#AIRTIME
mkdir -p resources/airtime
mkdir -p resources/airtime/verify
mkdir -p resources/Mtn-Airtime
mkdir -p resources/providers-airtime

#ATM
mkdir -p resources/atm
mkdir -p resources/nostro
mkdir -p resources/nostro/ug

#NOSTROS
mkdir -p resources/BOU-nostro

#SYSTEM
mkdir -p resources/exceptions
mkdir -p resources/logs
mkdir -p resources/logs/event-logs
mkdir -p resources/logs/exceptions
mkdir -p resources/logs/user

#CARDS
mkdir -p resources/merchant-payable-uganda
#---- interswitch ----------
mkdir -p resources/interswitch
mkdir -p resources/interswitch/merchant-payable
mkdir -p resources/interswitch/outgoing-suspnse

#-------- Visa --------------------------------
mkdir -p src/main/resources/visa
mkdir -p src/main/resources/visa/sms-acquiring

#IMT
mkdir -p resources/IMT


#run
#uncomment the below line if you want to run the project
#nohup java -jar emt-recon-server.jar &

echo "###### Installation complete ########"
