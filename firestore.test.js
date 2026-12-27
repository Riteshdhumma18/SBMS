const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_owner";
const BOB_UID = "bob_sales";
const CHARLIE_UID = "charlie_accountant";
const DAVE_UID = "dave_outsider";
const BIZ_A = "biz_alpha";
const BIZ_B = "biz_beta";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validBusinessPayload(ownerId, name = "Sharma Electronics", members = [ownerId]) {
  const now = new Date(Date.now() - 5000);
  return {
    ownerId,
    ownerName: "Ritesh Sharma",
    memberUids: members,
    name,
    legalName: "Sharma Electronics Pvt Ltd",
    businessType: "RETAIL",
    businessCategory: "Electronics & Appliances",
    address: "42 Link Road, Andheri East",
    stateCode: "27",
    stateName: "Maharashtra",
    city: "Mumbai",
    pinCode: "400069",
    contactNumber: "+919876543210",
    email: "accounts@sharma.in",
    gstRegistered: true,
    gstin: "27AABCS1429B1ZS",
    pan: "AABCS1429B",
    invoicePrefix: "SE",
    financialYearStartMonth: 4,
    currencyCode: "INR",
    compositionScheme: false,
    createdAt: now,
    updatedAt: now,
  };
}

function validMembershipPayload(businessId, userId, role, members, invitedByUid, displayName = "Member") {
  const now = new Date(Date.now() - 5000);
  return {
    businessId,
    userId,
    memberUids: members,
    displayName,
    email: `${userId}@vyapar.in`,
    role,
    status: "ACTIVE",
    invitedByUid,
    createdAt: now,
    updatedAt: now,
  };
}

function validSettingsPayload(businessId, ownerId, members = [ownerId]) {
  const now = new Date(Date.now() - 5000);
  return {
    businessId,
    ownerId,
    memberUids: members,
    financialYearStartMonth: 4,
    financialYearLabel: "FY 2026-27",
    invoicePrefix: "SE",
    currencyCode: "INR",
    gstRegistered: true,
    compositionScheme: false,
    createdAt: now,
    updatedAt: now,
  };
}

async function bootstrapBusinessForAlice(aliceDb, businessId = BIZ_A) {
  const batch = aliceDb.batch();
  const bizRef = aliceDb.collection("businesses").doc(businessId);
  const memRef = bizRef.collection("memberships").doc(ALICE_UID);
  const setRef = bizRef.collection("settings").doc("general");
  batch.set(bizRef, validBusinessPayload(ALICE_UID));
  batch.set(memRef, validMembershipPayload(businessId, ALICE_UID, "OWNER", [ALICE_UID], ALICE_UID, "Ritesh Sharma"));
  batch.set(setRef, validSettingsPayload(businessId, ALICE_UID));
  await assertSucceeds(batch.commit());
}

test("Unauthenticated user cannot read or write profiles or businesses", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(unauthDb.collection("businesses").doc(BIZ_A).set(validBusinessPayload(ALICE_UID)));
});

test("Owner can atomically bootstrap business, OWNER membership, and settings; profile update works", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const now = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Ritesh Sharma",
      email: "ritesh@example.com",
      phone: "+919876543210",
      designation: "Founder",
      createdAt: now,
      updatedAt: now,
    })
  );

  await bootstrapBusinessForAlice(aliceDb, BIZ_A);

  await assertSucceeds(
    aliceDb.collection("businesses").where("memberUids", "array-contains", ALICE_UID).get()
  );

  await assertSucceeds(
    aliceDb.collection("businesses").doc(BIZ_A).update({
      name: "Sharma Retail Hub",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject ghost field on update
  await assertFails(
    aliceDb.collection("businesses").doc(BIZ_A).update({
      isVerified: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject @DocumentId 'id' leakage
  await assertFails(
    aliceDb.collection("businesses").doc("biz_bad").set({
      id: "biz_bad",
      ...validBusinessPayload(ALICE_UID),
    })
  );
});

test("Multi-business & outsider isolation: non-member Dave cannot read, query, or modify Alice's business", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);

  const daveDb = testEnv.authenticatedContext(DAVE_UID).firestore();
  await assertFails(daveDb.collection("businesses").doc(BIZ_A).get());
  await assertFails(daveDb.collection("businesses").doc(BIZ_A).collection("settings").doc("general").get());
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).update({
      name: "Hijacked",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Querying without memberUids array-contains fails rules
  await assertFails(daveDb.collection("businesses").get());
});

test("RBAC enforcement: Salesperson can bill but cannot edit settings or ledger; Accountant can write ledger", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);

  const allMembers = [ALICE_UID, BOB_UID, CHARLIE_UID];
  const bizRef = aliceDb.collection("businesses").doc(BIZ_A);
  await assertSucceeds(bizRef.update({ memberUids: allMembers, updatedAt: new Date(Date.now() - 2000) }));
  await assertSucceeds(
    bizRef.collection("memberships").doc(BOB_UID).set(
      validMembershipPayload(BIZ_A, BOB_UID, "SALESPERSON", allMembers, ALICE_UID, "Bob Sales")
    )
  );
  await assertSucceeds(
    bizRef.collection("memberships").doc(CHARLIE_UID).set(
      validMembershipPayload(BIZ_A, CHARLIE_UID, "ACCOUNTANT", allMembers, ALICE_UID, "Charlie CA")
    )
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 1000);

  // Salesperson Bob CAN read business settings, CANNOT update settings or delete business
  await assertSucceeds(bobDb.collection("businesses").doc(BIZ_A).collection("settings").doc("general").get());
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("settings").doc("general").update({
      invoicePrefix: "HACK",
      updatedAt: now,
    })
  );
  await assertFails(bobDb.collection("businesses").doc(BIZ_A).delete());

  // Salesperson Bob CAN issue TAX_INVOICE, CANNOT create PURCHASE_BILL or LedgerEntry
  await assertSucceeds(
    bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_sales_1").set({
      ownerId: BOB_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      invoiceNumber: "SE-0001",
      invoiceType: "TAX_INVOICE",
      partyId: "party_1",
      partyName: "Patel Traders",
      placeOfSupplyStateCode: "27",
      supplyType: "INTRA_STATE",
      status: "ISSUED",
      taxableTotalPaise: 100000,
      cgstTotalPaise: 9000,
      sgstTotalPaise: 9000,
      igstTotalPaise: 0,
      cessTotalPaise: 0,
      grandTotalPaise: 118000,
      paidAmountPaise: 0,
      itemCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_purch_bad").set({
      ownerId: BOB_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      invoiceNumber: "PUR-1",
      invoiceType: "PURCHASE_BILL",
      partyId: "sup_1",
      partyName: "Vendor",
      placeOfSupplyStateCode: "27",
      supplyType: "INTRA_STATE",
      status: "ISSUED",
      taxableTotalPaise: 50000,
      cgstTotalPaise: 4500,
      sgstTotalPaise: 4500,
      igstTotalPaise: 0,
      cessTotalPaise: 0,
      grandTotalPaise: 59000,
      paidAmountPaise: 0,
      itemCount: 1,
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("ledger").doc("led_bad").set({
      ownerId: BOB_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      accountCode: "1100",
      accountName: "Cash",
      accountType: "ASSET",
      debitPaise: 1000,
      creditPaise: 0,
      referenceType: "MANUAL",
      narration: "Unauthorized entry",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Accountant Charlie CAN write LedgerEntry, CANNOT delete ledger or edit business settings
  const charlieLedgerRef = charlieDb.collection("businesses").doc(BIZ_A).collection("ledger").doc("led_1");
  await assertSucceeds(
    charlieLedgerRef.set({
      ownerId: CHARLIE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      accountCode: "1100",
      accountName: "Accounts Receivable",
      accountType: "ASSET",
      debitPaise: 118000,
      creditPaise: 0,
      referenceType: "INVOICE",
      referenceId: "inv_sales_1",
      narration: "Invoice SE-0001",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(charlieLedgerRef.delete());
  await assertFails(
    charlieDb.collection("businesses").doc(BIZ_A).update({
      name: "CA Override",
      updatedAt: now,
    })
  );
});

test("Business-level isolation rejects mismatched businessId on products", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const now = new Date(Date.now() - 1000);

  await assertFails(
    aliceDb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_bad").set({
      ownerId: ALICE_UID,
      businessId: BIZ_B,
      memberUids: [ALICE_UID],
      name: "Cross Leak Bulb",
      sku: "LED-BAD",
      hsnSacCode: "8539",
      unit: "PCS",
      gstRatePercent: 18,
      cessPercent: 0,
      purchasePricePaise: 100,
      sellingPricePaise: 200,
      mrpPaise: 250,
      stockQuantityMillis: 1000,
      reorderLevelMillis: 0,
      taxInclusive: false,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("Products support expiryDateMillis, invoices support lineItems/invoiceDateMillis, and Salesperson can only decrement stock", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const allMembers = [ALICE_UID, BOB_UID];
  const bizRef = aliceDb.collection("businesses").doc(BIZ_A);
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(bizRef.update({ memberUids: allMembers, updatedAt: now }));
  await assertSucceeds(
    bizRef.collection("memberships").doc(BOB_UID).set(
      validMembershipPayload(BIZ_A, BOB_UID, "SALESPERSON", allMembers, ALICE_UID, "Bob Sales")
    )
  );

  const prodRef = bizRef.collection("products").doc("prod_milk");
  await assertSucceeds(
    prodRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      name: "A2 Dairy Milk 1L",
      sku: "MILK-1L",
      hsnSacCode: "0401",
      unit: "PKT",
      gstRatePercent: 0,
      cessPercent: 0,
      purchasePricePaise: 6000,
      sellingPricePaise: 7500,
      mrpPaise: 8000,
      stockQuantityMillis: 20000,
      reorderLevelMillis: 5000,
      expiryDateMillis: Date.now() + 7 * 86400000,
      taxInclusive: true,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  await assertSucceeds(
    bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_line_1").set({
      ownerId: BOB_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      invoiceNumber: "SE-0002",
      invoiceType: "POS_RECEIPT",
      partyId: "walk_in",
      partyName: "Walk-in Customer",
      placeOfSupplyStateCode: "27",
      supplyType: "INTRA_STATE",
      status: "PAID",
      taxableTotalPaise: 15000,
      cgstTotalPaise: 0,
      sgstTotalPaise: 0,
      igstTotalPaise: 0,
      cessTotalPaise: 0,
      grandTotalPaise: 15000,
      paidAmountPaise: 15000,
      itemCount: 1,
      invoiceDateMillis: Date.now(),
      lineItems: [{ productId: "prod_milk", productName: "A2 Dairy Milk 1L", quantityMillis: 2000, taxablePaise: 15000, gstPaise: 0 }],
      createdAt: now,
      updatedAt: now,
    })
  );

  // Salesperson CAN decrement stockQuantityMillis on sale
  await assertSucceeds(
    bobDb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_milk").update({
      stockQuantityMillis: 18000,
      updatedAt: now,
    })
  );

  // Salesperson CANNOT tamper with sellingPricePaise
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("products").doc("prod_milk").update({
      sellingPricePaise: 100,
      updatedAt: now,
    })
  );
});

test("Stock movements audit log and idempotency locks are immutable and business-isolated", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const now = new Date(Date.now() - 1000);
  const bizRef = aliceDb.collection("businesses").doc(BIZ_A);

  await assertSucceeds(
    bizRef.collection("branches").doc("branch_west").set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      name: "Andheri West Store",
      code: "AW-01",
      isPrimary: false,
      active: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  const movRef = bizRef.collection("stock_movements").doc("mov_1");
  await assertSucceeds(
    movRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      productId: "prod_1",
      productName: "Copper Wire",
      sku: "CW-10",
      barcode: "8901234567890",
      movementType: "STOCK_IN",
      quantityDeltaMillis: 5000,
      previousStockMillis: 0,
      newStockMillis: 5000,
      unitCostPaise: 25000,
      weightedAvgCostAfterPaise: 25000,
      branchId: "MAIN",
      branchName: "Main Store",
      referenceType: "MANUAL",
      referenceId: "ref_1",
      actorUid: ALICE_UID,
      movementDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Stock movements are immutable audit records (no updates or deletes allowed)
  await assertFails(movRef.update({ newStockMillis: 99999, updatedAt: now }));
  await assertFails(movRef.delete());

  // Idempotency stock lock is create-once and immutable
  const lockRef = bizRef.collection("stock_locks").doc("inv_1_SALE");
  await assertSucceeds(
    lockRef.set({
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      actorUid: ALICE_UID,
      referenceId: "inv_1",
      movementType: "SALE",
      createdAt: now,
    })
  );
  await assertFails(lockRef.delete());
});

test("POS billing rules enforce Draft-only editing, finalized immutability, monotonic counters, and immutable payments/audits", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const now = new Date(Date.now() - 1000);
  const bizRef = aliceDb.collection("businesses").doc(BIZ_A);

  // Monotonic invoice counter creation & increment
  const counterRef = bizRef.collection("invoice_counters").doc("SE_2627");
  await assertSucceeds(
    counterRef.set({
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      prefix: "SE",
      financialYearCode: "26-27",
      nextSeq: 2,
      updatedByUid: ALICE_UID,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    counterRef.update({
      nextSeq: 3,
      updatedByUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Counter rollback or non-monotonic update is rejected
  await assertFails(
    counterRef.update({
      nextSeq: 2,
      updatedByUid: ALICE_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(counterRef.delete());

  // Draft invoice can be edited & finalized
  const draftRef = bizRef.collection("invoices").doc("inv_draft_1");
  await assertSucceeds(
    draftRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      invoiceNumber: "DRF-SE-0001",
      invoiceType: "TAX_INVOICE",
      partyId: "party_1",
      partyName: "Patel Traders",
      placeOfSupplyStateCode: "04",
      supplyType: "INTRA_UT",
      status: "DRAFT",
      taxableTotalPaise: 10000,
      cgstTotalPaise: 900,
      sgstTotalPaise: 0,
      utgstTotalPaise: 900,
      igstTotalPaise: 0,
      cessTotalPaise: 0,
      discountTotalPaise: 0,
      invoiceDiscountPaise: 0,
      roundOffPaise: 0,
      grandTotalPaise: 11800,
      paidAmountPaise: 0,
      itemCount: 1,
      paymentMethod: "CASH",
      taxEngineVersion: "2026.1-IN-GST",
      financialYearCode: "26-27",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Updating totals & invoiceNumber while status is DRAFT succeeds
  await assertSucceeds(
    draftRef.update({
      invoiceNumber: "SE/26-27/0002",
      taxableTotalPaise: 20000,
      cgstTotalPaise: 1800,
      utgstTotalPaise: 1800,
      grandTotalPaise: 23600,
      status: "ISSUED",
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Once finalized (ISSUED), tampering with grandTotalPaise or lineItems fails rules!
  await assertFails(
    draftRef.update({
      grandTotalPaise: 100,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Separate payment transaction (never CREDIT) succeeds and is immutable
  const payRef = bizRef.collection("payment_transactions").doc("pay_1");
  await assertSucceeds(
    payRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      invoiceId: "inv_draft_1",
      invoiceNumber: "SE/26-27/0002",
      invoiceType: "TAX_INVOICE",
      partyId: "party_1",
      partyName: "Patel Traders",
      direction: "INFLOW",
      paymentMode: "UPI",
      amountPaise: 23600,
      actorUid: ALICE_UID,
      paymentDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(payRef.update({ amountPaise: 1, updatedAt: now }));
  await assertFails(payRef.delete());

  // CREDIT payment mode is rejected in payment_transactions (unpaid credit is never cash)
  await assertFails(
    bizRef.collection("payment_transactions").doc("pay_credit_bad").set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      invoiceId: "inv_draft_1",
      invoiceNumber: "SE/26-27/0002",
      invoiceType: "TAX_INVOICE",
      partyId: "party_1",
      partyName: "Patel Traders",
      direction: "INFLOW",
      paymentMode: "CREDIT",
      amountPaise: 23600,
      actorUid: ALICE_UID,
      paymentDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Immutable invoice audit log
  const auditRef = bizRef.collection("invoice_audit_logs").doc("audit_1");
  await assertSucceeds(
    auditRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      invoiceId: "inv_draft_1",
      invoiceNumber: "SE/26-27/0002",
      action: "FINALIZED",
      summary: "Finalized SE/26-27/0002 via POS",
      actorUid: ALICE_UID,
      actorName: "Ritesh Sharma",
      eventDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(auditRef.update({ summary: "Tampered", updatedAt: now }));
  await assertFails(auditRef.delete());
});

test("Supplier fields, PURCHASE_ORDER, PURCHASE_BILL, ITC ledger, and RBAC enforced", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID).firestore();
  const invMgrUid = "eve_invmgr";
  const eveDb = testEnv.authenticatedContext(invMgrUid).firestore();
  const now = new Date(Date.now() - 5000);

  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const aliceBiz = aliceDb.collection("businesses").doc(BIZ_A);
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(BOB_UID).set(
      validMembershipPayload(BIZ_A, BOB_UID, "SALESPERSON", [ALICE_UID, BOB_UID], ALICE_UID, "Bob Sales")
    )
  );
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(invMgrUid).set(
      validMembershipPayload(BIZ_A, invMgrUid, "INVENTORY_MANAGER", [ALICE_UID, BOB_UID, invMgrUid], ALICE_UID, "Eve Inventory")
    )
  );

  // Create & update supplier with contactPerson, paymentTerms, archived
  const supRef = aliceBiz.collection("parties").doc("sup_1");
  await assertSucceeds(
    supRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID, BOB_UID, invMgrUid],
      name: "Surat Electrical Distributors",
      partyType: "SUPPLIER",
      gstin: "24AABCS9910E1Z2",
      stateCode: "24",
      stateName: "Gujarat",
      phone: "+919825077889",
      email: "billing@suratelectrical.in",
      billingAddress: "GIDC Block 14, Surat",
      contactPerson: "Kiran Desai",
      paymentTerms: "Net 30 Days",
      archived: false,
      creditLimitPaise: 5000000,
      openingBalancePaise: 0,
      currentBalancePaise: 0,
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertSucceeds(
    supRef.update({
      contactPerson: "Kiran M. Desai",
      paymentTerms: "Net 45 Days",
      archived: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // INVENTORY_MANAGER can create PURCHASE_ORDER; SALESPERSON cannot
  const poPayload = {
    ownerId: invMgrUid,
    businessId: BIZ_A,
    memberUids: [ALICE_UID, invMgrUid],
    invoiceNumber: "PO/26-27/0001",
    invoiceType: "PURCHASE_ORDER",
    partyId: "sup_1",
    partyName: "Surat Electrical Distributors",
    placeOfSupplyStateCode: "27",
    supplyType: "INTER_STATE",
    status: "ISSUED",
    taxableTotalPaise: 100000,
    cgstTotalPaise: 0,
    sgstTotalPaise: 0,
    igstTotalPaise: 18000,
    cessTotalPaise: 0,
    grandTotalPaise: 118000,
    paidAmountPaise: 0,
    itemCount: 1,
    paymentTerms: "Net 30 Days",
    dueDateMillis: Date.now() + 86400000,
    itcEligible: true,
    itcIgstPaise: 18000,
    idempotencyKey: "idem_po_1",
    createdAt: now,
    updatedAt: now,
  };
  await assertSucceeds(
    eveDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("po_1").set(poPayload)
  );
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("po_bob").set({
      ...poPayload,
      ownerId: BOB_UID,
    })
  );

  // Duplicate lock protection: creating works; updating/deleting fails
  const lockRef = aliceBiz.collection("stock_locks").doc("pur_inv_sup_1_SED810");
  await assertSucceeds(
    lockRef.set({
      businessId: BIZ_A,
      memberUids: [ALICE_UID, invMgrUid],
      actorUid: ALICE_UID,
      referenceId: "pur_1",
      movementType: "SUPPLIER_INVOICE",
      createdAt: now,
    })
  );
  await assertFails(lockRef.update({ referenceId: "pur_2" }));
  await assertFails(lockRef.delete());

  // Separate immutable input_tax_records ledger
  const itcPayload = {
    ownerId: ALICE_UID,
    businessId: BIZ_A,
    memberUids: [ALICE_UID, BOB_UID, invMgrUid],
    invoiceId: "pur_1",
    invoiceNumber: "PUR/26-27/0001",
    supplierInvoiceNumber: "SED-810",
    supplierId: "sup_1",
    supplierName: "Surat Electrical Distributors",
    supplierGstin: "24AABCS9910E1Z2",
    recordType: "PURCHASE_ITC",
    supplyType: "INTER_STATE",
    taxableValuePaise: 100000,
    cgstPaise: 0,
    sgstPaise: 0,
    utgstPaise: 0,
    igstPaise: 18000,
    cessPaise: 0,
    totalItcPaise: 18000,
    itcEligible: true,
    financialYearCode: "26-27",
    invoiceDateMillis: Date.now(),
    actorUid: ALICE_UID,
    createdAt: now,
    updatedAt: now,
  };
  const itcRef = aliceBiz.collection("input_tax_records").doc("itc_1");
  await assertSucceeds(itcRef.set(itcPayload));
  await assertSucceeds(itcRef.get());
  await assertFails(itcRef.update({ totalItcPaise: 99999, updatedAt: now }));
  await assertFails(itcRef.delete());

  // SALESPERSON and outsider cannot create/read input_tax_records
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("input_tax_records").doc("itc_bob").set({
      ...itcPayload,
      ownerId: BOB_UID,
      actorUid: BOB_UID,
    })
  );
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("input_tax_records").doc("itc_1").get()
  );

  // Purchase audit trail actions accepted
  await assertSucceeds(
    aliceBiz.collection("invoice_audit_logs").doc("aud_pur_1").set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID],
      invoiceId: "pur_1",
      invoiceNumber: "PUR/26-27/0001",
      action: "PURCHASE_FINALIZED",
      summary: "Purchase finalized (Sup Inv: SED-810)",
      actorUid: ALICE_UID,
      actorName: "Ritesh Sharma",
      eventDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
});

test("CRM: customer fields, immutable customer_notes, RBAC, and cross-business isolation", async () => {
  const now = new Date();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID).firestore();
  const invMgrUid = "eve_inv_mgr";
  const eveDb = testEnv.authenticatedContext(invMgrUid).firestore();

  await testEnv.withSecurityRulesDisabled(async (context) => {
    const admin = context.firestore();
    await admin.collection("businesses").doc(BIZ_A).set({
      ownerId: ALICE_UID,
      memberUids: [ALICE_UID, BOB_UID, invMgrUid],
      name: "Bharat Traders",
      ownerName: "Ritesh Sharma",
      businessType: "RETAIL",
      category: "Electronics",
      address: "MG Road",
      stateCode: "27",
      stateName: "Maharashtra",
      city: "Mumbai",
      pinCode: "400001",
      contactNumber: "+919876543210",
      email: "owner@bharat.in",
      gstRegistered: true,
      financialYearStartMonth: 4,
      invoicePrefix: "BKE",
      compositionScheme: false,
      createdAt: now,
      updatedAt: now,
    });
    await admin.collection("businesses").doc(BIZ_A).collection("memberships").doc(ALICE_UID).set({
      userId: ALICE_UID, businessId: BIZ_A, role: "OWNER", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await admin.collection("businesses").doc(BIZ_A).collection("memberships").doc(BOB_UID).set({
      userId: BOB_UID, businessId: BIZ_A, role: "SALESPERSON", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await admin.collection("businesses").doc(BIZ_A).collection("memberships").doc(invMgrUid).set({
      userId: invMgrUid, businessId: BIZ_A, role: "INVENTORY_MANAGER", status: "ACTIVE", createdAt: now, updatedAt: now,
    });
    await admin.collection("businesses").doc(BIZ_B).set({
      ownerId: DAVE_UID,
      memberUids: [DAVE_UID],
      name: "Dave Retail",
      ownerName: "Dave",
      businessType: "RETAIL",
      category: "Grocery",
      address: "Station Rd",
      stateCode: "24",
      stateName: "Gujarat",
      city: "Surat",
      pinCode: "395001",
      contactNumber: "+919825011111",
      email: "dave@retail.in",
      gstRegistered: false,
      financialYearStartMonth: 4,
      invoicePrefix: "DVR",
      compositionScheme: false,
      createdAt: now,
      updatedAt: now,
    });
  });

  const aliceBiz = aliceDb.collection("businesses").doc(BIZ_A);
  const custRef = aliceBiz.collection("parties").doc("cust_crm_1");
  await assertSucceeds(
    custRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: [ALICE_UID, BOB_UID, invMgrUid],
      name: "Patel Supermart LLP",
      partyType: "CUSTOMER",
      stateCode: "27",
      stateName: "Maharashtra",
      phone: "+919811144556",
      email: "orders@patel.in",
      customerCategory: "Wholesale",
      customerGroup: "Key Accounts",
      notes: "Prefers morning delivery",
      registrationDateMillis: Date.now() - 86400000 * 10,
      archived: false,
      creditLimitPaise: 5000000,
      openingBalancePaise: 0,
      currentBalancePaise: 0,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Update CRM fields allowed for SALESPERSON
  await assertSucceeds(
    bobDb.collection("businesses").doc(BIZ_A).collection("parties").doc("cust_crm_1").update({
      customerCategory: "VIP",
      customerGroup: "Loyalty Gold",
      notes: "Upgraded to VIP tier",
      updatedAt: now,
    })
  );

  // Reject cross-business customer access by Dave (owner of BIZ_B)
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("parties").doc("cust_crm_1").get()
  );
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("parties")
      .where("memberUids", "array-contains", DAVE_UID).get()
  );

  // Add customer note as SALESPERSON
  const notePayload = {
    ownerId: BOB_UID,
    businessId: BIZ_A,
    memberUids: [ALICE_UID, BOB_UID, invMgrUid],
    customerId: "cust_crm_1",
    customerName: "Patel Supermart LLP",
    noteType: "FOLLOW_UP",
    content: "Follow up on festive order on Friday.",
    actorUid: BOB_UID,
    actorName: "Bob Sales",
    noteDateMillis: Date.now(),
    createdAt: now,
    updatedAt: now,
  };
  const bobNoteRef = bobDb.collection("businesses").doc(BIZ_A).collection("customer_notes").doc("note_1");
  await assertSucceeds(bobNoteRef.set(notePayload));

  // Cross-business forged businessId inside BIZ_A fails
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("customer_notes").doc("note_bad_biz").set({
      ...notePayload,
      businessId: BIZ_B,
    })
  );

  // INVENTORY_MANAGER cannot create customer notes
  await assertFails(
    eveDb.collection("businesses").doc(BIZ_A).collection("customer_notes").doc("note_eve").set({
      ...notePayload,
      ownerId: invMgrUid,
      actorUid: invMgrUid,
    })
  );

  // Outsider (Dave) cannot read or list BIZ_A customer notes
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("customer_notes").doc("note_1").get()
  );
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("customer_notes")
      .where("memberUids", "array-contains", DAVE_UID).get()
  );

  // Notes are immutable (no update)
  await assertFails(bobNoteRef.update({ content: "Tampered" }));

  // Author or Owner can delete
  await assertSucceeds(aliceBiz.collection("customer_notes").doc("note_1").delete());
});

test("Expenses & Double-Entry Accounting: balanced Dr==Cr, reversal-only, custom categories, RBAC & cross-business isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID).firestore();
  const now = new Date(Date.now() - 3000);
  const allMembers = [ALICE_UID, BOB_UID, CHARLIE_UID];

  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const aliceBiz = aliceDb.collection("businesses").doc(BIZ_A);
  await assertSucceeds(aliceBiz.update({ memberUids: allMembers, updatedAt: now }));
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(BOB_UID).set(
      validMembershipPayload(BIZ_A, BOB_UID, "SALESPERSON", allMembers, ALICE_UID, "Bob Sales")
    )
  );
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(CHARLIE_UID).set(
      validMembershipPayload(BIZ_A, CHARLIE_UID, "ACCOUNTANT", allMembers, ALICE_UID, "Charlie CA")
    )
  );

  // Custom expense category create & RBAC
  const catRef = aliceBiz.collection("expense_categories").doc("cat_pantry");
  await assertSucceeds(
    catRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      name: "Staff Tea & Pantry",
      accountCode: "5900",
      description: "Daily store tea & water",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("expense_categories").doc("cat_bob").set({
      ownerId: BOB_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      name: "Unauthorized",
      accountCode: "5900",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Expense with custom category, separated GST ITC, OCR flag, receipt thumbnail
  const expRef = charlieDb.collection("businesses").doc(BIZ_A).collection("expenses").doc("exp_1");
  await assertSucceeds(
    expRef.set({
      ownerId: CHARLIE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      expenseNumber: "EXP/26-27/0001",
      title: "Tata Power Electricity Bill",
      category: "ELECTRICITY",
      amountPaise: 400000,
      gstInputCreditPaise: 72000,
      gstRatePercent: 18,
      cgstPaise: 36000,
      sgstPaise: 36000,
      igstPaise: 0,
      paymentMode: "UPI",
      vendorName: "Tata Power",
      vendorGstin: "27AAACT0602R1Z3",
      vendorInvoiceNumber: "TP-991",
      receiptImageBase64: "dGVzdC1yZWNlaXB0",
      receiptExtractedByOcr: true,
      status: "POSTED",
      journalEntryId: "jv_1",
      expenseDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
  // Silent deletion of posted expense is strictly blocked
  await assertFails(aliceBiz.collection("expenses").doc("exp_1").delete());
  // Tampering with posted expense amountPaise is blocked
  await assertFails(expRef.update({ amountPaise: 100, updatedAt: new Date(Date.now() - 1000) }));

  // Balanced double-entry journal entry succeeds
  const jvRef = charlieDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_1");
  const balancedPayload = {
    ownerId: CHARLIE_UID,
    businessId: BIZ_A,
    memberUids: allMembers,
    entryNumber: "JV-E/26-27/0001",
    entryDateMillis: Date.now(),
    referenceType: "EXPENSE",
    referenceId: "exp_1",
    narration: "Electricity bill with separate CGST/SGST ITC",
    status: "POSTED",
    totalDebitPaise: 472000,
    totalCreditPaise: 472000,
    lines: [
      { accountCode: "5110", accountName: "Electricity Expense", accountType: "EXPENSE", debitPaise: 400000, creditPaise: 0 },
      { accountCode: "1300", accountName: "GST ITC CGST", accountType: "ASSET", debitPaise: 36000, creditPaise: 0 },
      { accountCode: "1310", accountName: "GST ITC SGST", accountType: "ASSET", debitPaise: 36000, creditPaise: 0 },
      { accountCode: "1020", accountName: "Bank Account", accountType: "ASSET", debitPaise: 0, creditPaise: 472000 },
    ],
    actorUid: CHARLIE_UID,
    actorName: "Charlie CA",
    createdAt: now,
    updatedAt: now,
  };
  await assertSucceeds(jvRef.set(balancedPayload));

  // Unbalanced journal entry (Dr != Cr) is strictly rejected!
  await assertFails(
    charlieDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_unbalanced").set({
      ...balancedPayload,
      totalCreditPaise: 471999,
    })
  );

  // Zero-total journal entry rejected
  await assertFails(
    charlieDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_zero").set({
      ...balancedPayload,
      totalDebitPaise: 0,
      totalCreditPaise: 0,
    })
  );

  // SALESPERSON blocked from creating or reading journal_entries
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_1").get()
  );
  await assertFails(
    bobDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_bob").set({
      ...balancedPayload,
      ownerId: BOB_UID,
      actorUid: BOB_UID,
    })
  );

  // Outsider (Dave) blocked from listing/reading BIZ_A expenses & journal_entries
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("expenses").where("memberUids", "array-contains", DAVE_UID).get()
  );
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("journal_entries").where("memberUids", "array-contains", DAVE_UID).get()
  );
  await assertFails(
    daveDb.collection("businesses").doc(BIZ_A).collection("journal_entries").doc("jv_1").get()
  );

  // Cannot edit amounts or delete posted journal
  await assertFails(jvRef.update({ totalDebitPaise: 1000, updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(aliceBiz.collection("journal_entries").doc("jv_1").delete());

  // Reversal transition POSTED -> REVERSED succeeds
  await assertSucceeds(
    jvRef.update({
      status: "REVERSED",
      reversedByEntryId: "jv_rev_1",
      reversalReason: "Duplicate utility bill",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Cannot re-open a REVERSED journal back to POSTED
  await assertFails(
    jvRef.update({
      status: "POSTED",
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Employee permissions, immutable activity logs, stock transfers, strict branch isolation, and disabled accounts", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const charlieDb = testEnv.authenticatedContext(CHARLIE_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const allMembers = [ALICE_UID, BOB_UID, CHARLIE_UID];

  await bootstrapBusinessForAlice(aliceDb, BIZ_A);
  const aliceBiz = aliceDb.collection("businesses").doc(BIZ_A);

  // Add branch-restricted MANAGER (Bob -> branch_main ONLY, allBranchesAccess: false)
  // and disabled/suspended ACCOUNTANT (Charlie)
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(BOB_UID).set({
      ...validMembershipPayload(BIZ_A, BOB_UID, "MANAGER", allMembers, ALICE_UID, "Bob Main Manager"),
      assignedBranchIds: ["branch_main"],
      allBranchesAccess: false,
      grantedPermissions: ["CREATE_SALES_INVOICE", "VIEW_SALES", "MANAGE_INVENTORY", "VIEW_REPORTS"],
      permissionOverridesEnabled: true,
    })
  );
  await assertSucceeds(
    aliceBiz.collection("memberships").doc(CHARLIE_UID).set({
      ...validMembershipPayload(BIZ_A, CHARLIE_UID, "ACCOUNTANT", allMembers, ALICE_UID, "Charlie Disabled"),
      status: "SUSPENDED",
      disabledReason: "Left organization",
    })
  );
  await assertSucceeds(
    aliceBiz.update({ memberUids: allMembers, updatedAt: new Date(Date.now() - 3000) })
  );

  // Employee creation with granular permissions & branch assignment succeeds for OWNER
  await assertSucceeds(
    aliceBiz.collection("employees").doc("emp_bob").set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      fullName: "Bob Main Manager",
      role: "MANAGER",
      email: "bob@vyapar.in",
      phone: "9876543210",
      monthlySalaryPaise: 4500000,
      active: true,
      linkedUserId: BOB_UID,
      assignedBranchId: "branch_main",
      assignedBranchName: "Main Store",
      assignedBranchIds: ["branch_main"],
      allBranchesAccess: false,
      grantedPermissions: ["CREATE_SALES_INVOICE", "VIEW_SALES", "MANAGE_INVENTORY", "VIEW_REPORTS"],
      permissionOverridesEnabled: true,
      inviteStatus: "ACTIVE",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Create two branches (branch_main and branch_pune)
  const branchPayload = (code, name, isPrimary) => ({
    ownerId: ALICE_UID,
    businessId: BIZ_A,
    memberUids: allMembers,
    name,
    code,
    city: isPrimary ? "Mumbai" : "Pune",
    stateCode: "27",
    managerName: "Bob Main Manager",
    isPrimary,
    active: true,
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(aliceBiz.collection("branches").doc("branch_main").set(branchPayload("MUM-01", "Mumbai HQ", true)));
  await assertSucceeds(aliceBiz.collection("branches").doc("branch_pune").set(branchPayload("PNQ-01", "Pune Showroom", false)));

  // Seed branch-scoped invoices & expenses on both branches
  const invPayload = (invNo, branchId, branchName) => ({
    ownerId: ALICE_UID,
    businessId: BIZ_A,
    memberUids: allMembers,
    invoiceNumber: invNo,
    invoiceType: "TAX_INVOICE",
    partyId: "cust_1",
    partyName: "Retail Customer",
    placeOfSupplyStateCode: "27",
    supplyType: "INTRA_STATE",
    status: "PAID",
    taxableTotalPaise: 100000,
    cgstTotalPaise: 9000,
    sgstTotalPaise: 9000,
    igstTotalPaise: 0,
    cessTotalPaise: 0,
    grandTotalPaise: 118000,
    paidAmountPaise: 118000,
    itemCount: 1,
    branchId,
    branchName,
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(aliceBiz.collection("invoices").doc("inv_main").set(invPayload("SE/26-27/001", "branch_main", "Mumbai HQ")));
  await assertSucceeds(aliceBiz.collection("invoices").doc("inv_pune").set(invPayload("SE/26-27/002", "branch_pune", "Pune Showroom")));

  const expPayload = (title, branchId, branchName) => ({
    ownerId: ALICE_UID,
    businessId: BIZ_A,
    memberUids: allMembers,
    title,
    category: "RENT",
    amountPaise: 500000,
    gstInputCreditPaise: 0,
    paymentMode: "BANK_TRANSFER",
    branchId,
    branchName,
    createdAt: now,
    updatedAt: now,
  });
  await assertSucceeds(aliceBiz.collection("expenses").doc("exp_main").set(expPayload("Mumbai Rent", "branch_main", "Mumbai HQ")));
  await assertSucceeds(aliceBiz.collection("expenses").doc("exp_pune").set(expPayload("Pune Rent", "branch_pune", "Pune Showroom")));

  // Strict branch isolation: Bob (assigned branch_main only) CAN read branch_main docs, DENIED branch_pune docs
  await assertSucceeds(bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_main").get());
  await assertFails(bobDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_pune").get());
  await assertSucceeds(bobDb.collection("businesses").doc(BIZ_A).collection("expenses").doc("exp_main").get());
  await assertFails(bobDb.collection("businesses").doc(BIZ_A).collection("expenses").doc("exp_pune").get());

  // Suspended/Disabled account (Charlie) is immediately DENIED reads, list queries, and writes
  await assertFails(charlieDb.collection("businesses").doc(BIZ_A).collection("invoices").doc("inv_main").get());
  await assertFails(charlieDb.collection("businesses").doc(BIZ_A).collection("expenses").doc("exp_main").get());
  for (const col of ["invoices", "products", "branches", "employees", "payment_transactions", "ledger", "stock_movements", "expenses"]) {
    await assertFails(
      charlieDb.collection("businesses").doc(BIZ_A).collection(col).where("memberUids", "array-contains", CHARLIE_UID).get()
    );
  }
  await assertFails(
    charlieDb.collection("businesses").doc(BIZ_A).collection("employee_activity_logs").doc("log_charlie").set({
      ownerId: CHARLIE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      actorUid: CHARLIE_UID,
      actorName: "Charlie",
      actorRole: "ACCOUNTANT",
      action: "EMPLOYEE_UPDATED",
      category: "EMPLOYEE",
      summary: "Should fail because suspended",
      eventDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );

  // Immutable employee_activity_logs: create works, update & delete strictly forbidden
  const logRef = aliceBiz.collection("employee_activity_logs").doc("log_1");
  await assertSucceeds(
    logRef.set({
      ownerId: ALICE_UID,
      businessId: BIZ_A,
      memberUids: allMembers,
      actorUid: ALICE_UID,
      actorName: "Ritesh Sharma",
      actorRole: "OWNER",
      targetEmployeeId: "emp_bob",
      targetName: "Bob Main Manager",
      branchId: "branch_main",
      branchName: "Mumbai HQ",
      action: "PERMISSIONS_UPDATED",
      category: "PERMISSION",
      summary: "Scoped Bob to Mumbai HQ only",
      eventDateMillis: Date.now(),
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(logRef.update({ summary: "Tampered", updatedAt: new Date(Date.now() - 1000) }));
  await assertFails(logRef.delete());

  // Stock transfers: reject source == target, allow valid transfer, allow IN_TRANSIT -> COMPLETED, forbid delete
  const trfPayload = (src, dst, status) => ({
    ownerId: ALICE_UID,
    businessId: BIZ_A,
    memberUids: allMembers,
    transferNumber: "TRF-2627-001",
    productId: "prod_1",
    productName: "LED TV 43",
    sku: "LED-43",
    unit: "PCS",
    sourceBranchId: src,
    sourceBranchName: "Mumbai HQ",
    targetBranchId: dst,
    targetBranchName: "Pune Showroom",
    quantityMillis: 5000,
    unitCostPaise: 2100000,
    totalValuePaise: 10500000,
    status,
    requestedByUid: ALICE_UID,
    requestedByName: "Ritesh Sharma",
    transferDateMillis: Date.now(),
    createdAt: now,
    updatedAt: now,
  });
  await assertFails(aliceBiz.collection("stock_transfers").doc("trf_same").set(trfPayload("branch_main", "branch_main", "COMPLETED")));
  const trfRef = aliceBiz.collection("stock_transfers").doc("trf_1");
  await assertSucceeds(trfRef.set(trfPayload("branch_main", "branch_pune", "IN_TRANSIT")));
  await assertSucceeds(
    trfRef.update({
      status: "COMPLETED",
      notes: "Received in good condition",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(trfRef.update({ status: "IN_TRANSIT", updatedAt: new Date(Date.now() - 500) }));
  await assertFails(trfRef.delete());
});


