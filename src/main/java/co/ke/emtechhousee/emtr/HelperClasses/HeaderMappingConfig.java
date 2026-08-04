package co.ke.emtechhousee.emtr.HelperClasses;


import com.fasterxml.jackson.annotation.JsonIgnore;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Index;

 import java.time.LocalDateTime;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;

public class HeaderMappingConfig {
    static String defaultTelcom;
    static LocalDateTime defaultReconDate;
    static String defaultType;
    public static void setDefaultTelcom(String telcom) {
        defaultTelcom = telcom;
    }

    public static void setDefaultReconDate(LocalDateTime reconDate) {
        defaultReconDate = reconDate;
    }

    public static void setType(String type) {
        defaultType = type;
    }



    public static Map<String, String> getFinacleMapping() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("SOURCE_ACCT", "origin");
        mapping.put("TRAN_DATE","transDate");
        mapping.put("TRAN_ID","tranId");
        mapping.put("SOL_ID","solId");
        mapping.put("DEST_ACCT","destinationAccount");
        mapping.put("REF_CRNCY_CODE","currency");
        mapping.put("PART_TRAN_SRL_NUM","partTranSrlNum");
        mapping.put("TRAN_SUB_TYPE", "tranSubType");
        mapping.put("PART_TRAN_TYPE","partTranType");
        mapping.put("VALUE_DATE", "valueDate");
        mapping.put("TRAN_AMT", "amount");
        mapping.put("TRAN_PARTICULAR","tranParticular");
        mapping.put("REF_NUM", "refNum");
        mapping.put("TRAN_RMKS","tranRemarks");
        mapping.put("BANK_ID","bankId");
        mapping.put("TRAN_PARTICULAR_2", "tranParticular_2");
        mapping.put("telcom", "telcom");
        mapping.put("reconDate", "reconDate");
        return mapping;

    }
    public static Map<String, String> getMadFinacle() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("SOL_ID", "solId");
        mapping.put("BRANCH_NAME","branchName");
        mapping.put("ACCT_NUM","glNumber");
        mapping.put("ACCT_NAME","accountName");
        mapping.put("TRAN_DATE","transDate");
        mapping.put("VALUE_DATE","valueDate");
        mapping.put("ENTRY_USER_ID","entryUserId");
        mapping.put("REF_NUM", "refNum");
        mapping.put("TRAN_ID","tranId");
        mapping.put("TRAN_TYPE", "tranType");
        mapping.put("TRAN_SUB_TYPE", "tranSubType");
        mapping.put("TRAN_PARTICULAR","tranParticular");
        mapping.put("TRAN_CRNCY_CODE","tranCurrencyCode");
        mapping.put("DEBIT", "debit");
        mapping.put("CREDIT","credit");
        mapping.put("BALANCE_TYPE", "balanceType");
        mapping.put("reconDate", "reconDate");
        return mapping;

    }

    public static Map<String, String> getThirdPartyMapping() {
        Map<String, String> mapping = new HashMap<>();

        mapping.put("Transaction ID", "transactionId");
        mapping.put("External Reference", "externalRef");
        mapping.put("Transaction Date", "transactionDate");
        mapping.put("Sender Mobile Number", "senderMobileNumber");
        mapping.put("Receiver Mobile Number", "receiverMobileNumber");
        mapping.put("Transaction Amount", "transactionAmount");
        mapping.put("Previous Balance","previousBalance");
        mapping.put("Post Balance","postBalance");
        mapping.put("Service Type", "serviceType");
        mapping.put("Status", "status");
        mapping.put("Service Charge", "serviceCharge");
        mapping.put("Provider", "provider");
        mapping.put("Currency", "provider");
        mapping.put("telcom", "telcom");
        mapping.put("reconDate", "reconDate");
        return mapping;

    }
    public static Map<String, String> getThirdPartyMappingemoner() {
        Map<String, String> mapping = new HashMap<>();

        mapping.put("Transaction ID", "transactionId");
        mapping.put("External Reference", "externalRef");
        mapping.put("Transaction Date", "transactionDate");
        mapping.put("Sender Mobile Number", "senderMobileNumber");
        mapping.put("Receiver Mobile Number", "receiverMobileNumber");
        mapping.put("Transaction Amount", "transactionAmount");
        mapping.put("Previous Balance","previousBalance");
        mapping.put("Post Balance","postBalance");
        mapping.put("Service Type", "serviceType");
        mapping.put("Status", "status");
        mapping.put("Currency", "currency");
        mapping.put("External Transaction Id", "externalTransactionId");
        mapping.put("telcom", "telcom");
        mapping.put("reconDate", "reconDate");
        return mapping;


    }

    public static Map<String, String> getmpesaMapings() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("Receipt No.", "refNum");
        mapping.put("Completion Time", "completionTime");
        mapping.put("Initiation Time", "initiationTime");
        mapping.put("Details", "details");
        mapping.put("Transaction Status", "transactionStatus");
        mapping.put("Paid In", "creditAmount");
        mapping.put("Withdrawn", "debitAmount");
        mapping.put("Currency", "fileCurr");
        mapping.put("Balance","balance");
        mapping.put("Balance Confirmed","balanceConfirmed");
        mapping.put("Reason Type","reasonType");
        mapping.put("Opposite Party","otherPartyInfo");
        mapping.put("A/C No.","accountNumber");
        mapping.put("telcom", "telcom");

        mapping.put("Linked Transaction ID","linkedAccount");
        mapping.put("reconDate", "reconDate");
        return mapping;
    }

    public static Map<String, String> getmpesaMapingsForex() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("Bank", "bank");
        mapping.put("MSISDN", "msisdn");
        mapping.put("C2B TransactionID", "c2bTransactionID");
        mapping.put("B2C TransactionID", "b2cTransactionID");
        mapping.put("Date", "date");
        mapping.put("Amount Source", "amountSource");
        mapping.put("Amount Destination", "amountDestination");
        mapping.put("Bank Rate","bankRate");
        mapping.put("VodaCash Rate","vodaCashRate");
        mapping.put("VodaCash Margin","vodaCashMargin");
        mapping.put("Bank Margin","bankMargin");
        mapping.put("reconDate", "reconDate");
        return mapping;
    }


    public static Map<String, String> getmpesaMapingsForexp2p() {
        Map<String, String> mapping = new HashMap<>();

        mapping.put("A Party", "aparty");
        mapping.put("B Party", "bparty");
        mapping.put("C2B Transaction ID", "c2bTransactionID");
        mapping.put("B2C Transaction ID", "b2cTransactionID");
        mapping.put("Date & Time", "date");
        mapping.put("Amount Sent", "amountSource");
        mapping.put("Amount Received", "amountDestination");
        mapping.put("Bank Rate","bankRate");
        mapping.put("Vodacash Rate","vodaCashRate");
        mapping.put("Vodacash Margin","vodaCashMargin");
        mapping.put("Bank Margin","bankMargin");
        mapping.put("reconDate", "reconDate");
        mapping.put("Currency Sent","currencySent");
        mapping.put("Currency Received","curencyReceived");
        mapping.put("Margin Currency","marginCurrency");
        mapping.put("Status", "status");
        return mapping;
    }


    public static Map<String, String> getbbctrans() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("CIF_ID", "cifId");
        mapping.put("CLIENT_NAME","clientName");
        mapping.put("REF_NUM","refNum");
        mapping.put("TRAN_ID","tranId");
        mapping.put("INTITULE_COMPTE","intituleCompte");
        mapping.put("CLIENT_ACCOUNT","clientAccount");
        mapping.put("SCHM_CODE","schmCode");
        mapping.put("SCHM_DESC", "schmDesc");
        mapping.put("MONTANT_USD","montantUsd");
        mapping.put("TYPE_TRANS", "typeTrans");
        mapping.put("TRAN_AMT", "tranAmt");
        mapping.put("TRAN_CRNCY_CODE","tranCrncyCode");
        mapping.put("TRAN_DATE", "tranDate");
        mapping.put("TRAN_PARTICULAR","tranParticular");
        mapping.put("TRAN_PARTICULAR_2","tranParticular2");
        mapping.put("TRAN_RMKS", "tranRmks");
        mapping.put("telcom", "telcom");
        mapping.put("reconDate", "reconDate");
        return mapping;

    }


    public static Map<String, String> getbbcreports() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("Nom du taux", "rateName");
        mapping.put("Détails","details");
        mapping.put("Type de transaction","transactionType");
        mapping.put("Taux unitaire","unitRate");
        mapping.put("Quantité","quantity");
        mapping.put("Montant de la transaction","transactionAmount");
        mapping.put("Valeur","value");
        mapping.put("Prime", "bonus");
        mapping.put("Charge","charge");
        mapping.put("telcom", "telcom");
        mapping.put("reconDate", "reconDate");
        return mapping;

    }
    public static Map<String, String> getRsc130fileMapping() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("ID", "dataId");
        mapping.put("MESSAGE_TYPE", "messageType");
        mapping.put("SENS", "sens");
        mapping.put("SWIFT_REFERENCE", "swiftReference");
        mapping.put("LICENSE_REFERENCE", "licenseReference");
        mapping.put("LICENSE_TYPE", "licenseType");
        mapping.put("CODE_CLIENT", "codeClient");
        mapping.put("BANK_CODIFICATION", "bankCodification");
        mapping.put("CODE_OPERATION", "codeOperation");
        mapping.put("NO_PAIMENT_INTERNE", "noPaimentInterne");
        mapping.put("EXECUTION_DATE", "executionDate");
        mapping.put("TRANSACTION_DATE", "transactionDate");
        mapping.put("SWIFT_CURRENCY", "swiftCurrency");
        mapping.put("RATE", "rate");
        mapping.put("SWIFT_AMOUNT", "swiftAmount");
        mapping.put("CURRENCY_CODE", "currencyCode");
        mapping.put("AMOUNT", "amount");
        mapping.put("PAYMENT_MODE", "paymentMode");
        mapping.put("ORIGIN_COUNTRY_CODE", "originCountryCode");
        mapping.put("DESTINATION_COUNTRY_CODE", "destinationCountryCode");
        mapping.put("BENEFICIARY", "beneficiary");
        mapping.put("CREDIT_ACCOUNT_NUMBER", "creditAccountNumber");
        mapping.put("BENEFICIARY_NAME", "beneficiaryName");
        mapping.put("SOL_ID", "solId");
        return mapping;
    }
    public static Map<String, String> getRsc237fileMapping() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("SOL_ID", "solId");
        mapping.put("BRANCH_SERVICEHUB_NO", "branchServicehubNo");
        mapping.put("CENTRAL_BANK_CODE", "centralBankCode");
        mapping.put("LICENSE_NO", "licenseNo");
        mapping.put("LICENSE_NO_2", "licenseNo2");
        mapping.put("LICENSE_NO_3", "licenseNo3");
        mapping.put("LICENSE_PURPOSE_CODE", "licensePurposeCode");
        mapping.put("TRANSACTION_TYPE", "transactionType");
        mapping.put("TRAN_DATE", "tranDate");
        mapping.put("SENDER_ACCT_NUM", "senderAcctNum");
        mapping.put("ACCT_NAME", "acctName");
        mapping.put("REMIT_CRNCY", "remitCrncy");
        mapping.put("REMIT_AMT", "remitAmt");
        mapping.put("BENEF_PARTY_ACCT", "benefPartyAcct");
        mapping.put("BENEF_PARTY_NAME", "benefPartyName");
        mapping.put("REMIT_INFO", "remitInfo");
        mapping.put("REMIT_INFO2", "remitInfo2");
        mapping.put("PURPOSE_CODE", "purposeCode");
        mapping.put("DESTINATION_COUNTRY", "destinationCountry");
        mapping.put("RECVR_BANK_57AD", "recvrBank57ad");
        mapping.put("TRAN_ID", "tranId");
        mapping.put("WI_NUM", "wiNum");
        mapping.put("TRAN_PARTICULAR", "tranParticular");
        mapping.put("RATE", "rate");
        mapping.put("DEBIT_AMOUNT", "debitAmount");
        mapping.put("TAG20_REF_NUM", "tag20RefNum");
        mapping.put("RCRE_USER_ID", "rcreUserId");
        mapping.put("RATE_CODE", "rateCode");
        mapping.put("FIN_RATE", "finRate");
        mapping.put("CONVERTED_AMOUNT", "convertedAmount");
        mapping.put("CHARGE_OPTION", "chargeOption");
        return mapping;
    }
    public static Map<String, String> getRsc050fileMapping() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("TRAN_DATE", "tranDate");
        mapping.put("PYMT_REF_NUM", "pymtRefNum");
        mapping.put("SWIFT_REF", "swiftRef");
        mapping.put("SENDER_ACCOUNT", "senderAccount");
        mapping.put("SENDERS_NAME", "sendersName");
        mapping.put("BENEF_PARTY_NAME", "benefPartyName");
        mapping.put("TRAN_PARTICULAR_2", "tranParticular2");
        mapping.put("DTH_INIT_SOL_ID", "dthInitSolId");
        mapping.put("RECV_BANK", "recvBank");
        mapping.put("PURPOSE", "purpose");
        mapping.put("AMOUNT", "amount");
        mapping.put("DEVISE", "devise");
        mapping.put("MAKER", "maker");
        mapping.put("VERIFIER", "verifier");
        mapping.put("STATUS", "status");
        mapping.put("AGENCE", "agence");
        mapping.put("PURPOSE_CODE", "purposeCode");
        mapping.put("SENDER_TO_RECVR_INFO", "senderToRecvrInfo");
        mapping.put("SOURCE", "source");
        return mapping;
    }
    public static Map<String, String> getDrcRscinvoiceMapping() {
        Map<String, String> mapping = new HashMap<>();
        mapping.put("N° RCC", "noRcc");
        mapping.put("Devise", "devise");
        mapping.put("Agence", "agence");
        mapping.put("Code Client", "codeClient");
        mapping.put("Désignation Client", "designationClient");
        mapping.put("Numero Licence", "numeroLicence");
        mapping.put("No Paiement", "noPaiement");
        mapping.put("Date Saisie", "dateSaisie");
        mapping.put("Date de validation", "dateDeValidation");
        mapping.put("Date de Facturation", "dateDeFacturation");
        mapping.put("Taux", "taux");
        mapping.put("Base RCC", "baseRcc");
        mapping.put("Montant RCC", "montantRcc");
        mapping.put("Source", "source");
        return mapping;
    }

}
