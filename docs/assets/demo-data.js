/* RestaurantMS web demo — demo dataset.
 * Generated together with src/main/resources/db/demo_data.sql so the web demo
 * and the desktop app show the same restaurant. Times are relative:
 *   ["ago", m] = m minutes ago · ["quarter", m] = m minutes after the next quarter hour
 *   ["day", d, "HH:MM"] = that time d days from today. */
window.RMS_DEMO = {
 "restaurant": "Friends Kitchen",
 "taxRate": 0.1,
 "branches": [
  {
   "key": "b1",
   "name": "Downtown",
   "address": "Central Square 1, Tashkent"
  },
  {
   "key": "b2",
   "name": "Airport",
   "address": "Terminal 2, Tashkent Airport"
  }
 ],
 "users": [
  {
   "username": "demo.manager",
   "passwordHash": "pbkdf2_sha256$600000$WxeK/KWM8HZhjo+ZGEoj6Q==$oZDEVi7d5ot9nQ46C3aMVVwdUeP8/X/Ihtlb1RNfwNo=",
   "fullName": "Malika Yusupova",
   "email": "manager@friends-kitchen.example",
   "role": "MANAGER",
   "branch": null,
   "active": true
  },
  {
   "username": "demo.receptionist",
   "passwordHash": "pbkdf2_sha256$600000$NawIrNg72nVv9RKakEzVFQ==$9fhxvKtTsxot4S9vnXDPkBrZKlt809yYarcre2rnfcM=",
   "fullName": "Jasur Aliyev",
   "email": "reception@friends-kitchen.example",
   "role": "RECEPTIONIST",
   "branch": "b1",
   "active": true
  },
  {
   "username": "demo.waiter",
   "passwordHash": "pbkdf2_sha256$600000$/pPfFGSrz7jhK+RWU7Y//A==$UONbasjd9JhAgYtKpdiZ7aRixRDeOm8VcyIiNMjXpUo=",
   "fullName": "Bekzod Toshmatov",
   "email": "waiter@friends-kitchen.example",
   "role": "WAITER",
   "branch": "b1",
   "active": true
  },
  {
   "username": "demo.chef",
   "passwordHash": "pbkdf2_sha256$600000$LbHYCVQeqP6au2KqIFqETA==$Nts3APY18/ejZL8hlCH+dTz//AC8Sn1UH855BecJa6Q=",
   "fullName": "Rustam Nazarov",
   "email": "chef@friends-kitchen.example",
   "role": "CHEF",
   "branch": "b1",
   "active": true
  },
  {
   "username": "demo.cashier",
   "passwordHash": "pbkdf2_sha256$600000$cmSZhaRVpEKcr9//+pF1NQ==$uz2ZRDZ4fpwgdE668gOj933SRbAgs/GIAypdx36gWG4=",
   "fullName": "Nilufar Saidova",
   "email": "cashier@friends-kitchen.example",
   "role": "CASHIER",
   "branch": "b1",
   "active": true
  },
  {
   "username": "sevara.i",
   "passwordHash": "pbkdf2_sha256$600000$ZM1WqrDjLnSe6zpXk6KY4Q==$932DIPSVdrpLcZlBIXsHeVTu/iCj5WNpBUp6pNY5d/k=",
   "fullName": "Sevara Ismoilova",
   "email": "sevara@friends-kitchen.example",
   "role": "WAITER",
   "branch": "b1",
   "active": false
  }
 ],
 "menus": {
  "b1": {
   "title": "Downtown Menu",
   "description": "Uzbek classics, grill and tea",
   "sections": [
    {
     "title": "Starters",
     "description": "Salads, soups and pastries",
     "items": [
      {
       "title": "Achichuk Salad",
       "description": "Tomato, cucumber and sweet onion",
       "price": 4.5
      },
      {
       "title": "Beef Samsa",
       "description": "Tandoor-baked pastry with spiced beef",
       "price": 3.2
      },
      {
       "title": "Lentil Soup",
       "description": "Red lentils, cumin and lemon",
       "price": 5.0
      }
     ]
    },
    {
     "title": "Mains",
     "description": "From the kazan and the grill",
     "items": [
      {
       "title": "Tashkent Plov",
       "description": "Rice with lamb, carrots, chickpeas and quail egg",
       "price": 11.5
      },
      {
       "title": "Lamb Shashlik",
       "description": "Two charcoal skewers with onions and naan",
       "price": 13.9
      },
      {
       "title": "Lagman",
       "description": "Hand-pulled noodles with beef and vegetables",
       "price": 9.8
      },
      {
       "title": "Manti",
       "description": "Five steamed dumplings with lamb and pumpkin",
       "price": 10.4
      },
      {
       "title": "Grilled Chicken",
       "description": "Half chicken, herb marinade and fries",
       "price": 12.2
      }
     ]
    },
    {
     "title": "Desserts",
     "description": "Sweet things",
     "items": [
      {
       "title": "Napoleon Cake",
       "description": "Layered puff pastry with vanilla cream",
       "price": 5.6
      },
      {
       "title": "Chak-chak",
       "description": "Fried dough with honey and walnuts",
       "price": 4.2
      }
     ]
    },
    {
     "title": "Drinks",
     "description": "Hot and cold",
     "items": [
      {
       "title": "Green Tea Pot",
       "description": "Loose-leaf green tea for the table",
       "price": 2.8
      },
      {
       "title": "Ayran",
       "description": "Chilled salted yoghurt drink",
       "price": 2.5
      },
      {
       "title": "Fresh Lemonade",
       "description": "Lemon, mint and soda",
       "price": 3.4
      },
      {
       "title": "Espresso",
       "description": "Double shot",
       "price": 2.6
      }
     ]
    }
   ]
  },
  "b2": {
   "title": "Airport Menu",
   "description": "Quick bites for travellers",
   "sections": [
    {
     "title": "Mains",
     "description": "Ready in ten minutes",
     "items": [
      {
       "title": "Tashkent Plov",
       "description": "Rice with lamb, carrots and chickpeas",
       "price": 12.5
      },
      {
       "title": "Chicken Wrap",
       "description": "Grilled chicken, salad and garlic sauce",
       "price": 8.9
      },
      {
       "title": "Beef Samsa",
       "description": "Tandoor-baked pastry with spiced beef",
       "price": 3.6
      }
     ]
    },
    {
     "title": "Drinks",
     "description": "Hot and cold",
     "items": [
      {
       "title": "Green Tea Pot",
       "description": "Loose-leaf green tea",
       "price": 3.2
      },
      {
       "title": "Espresso",
       "description": "Double shot",
       "price": 3.0
      }
     ]
    }
   ]
  }
 },
 "tables": {
  "b1": [
   {
    "number": "T-01",
    "capacity": 2,
    "location": "Window",
    "status": "OCCUPIED"
   },
   {
    "number": "T-02",
    "capacity": 2,
    "location": "Window",
    "status": "FREE"
   },
   {
    "number": "T-03",
    "capacity": 4,
    "location": "Main hall",
    "status": "OCCUPIED"
   },
   {
    "number": "T-04",
    "capacity": 4,
    "location": "Main hall",
    "status": "OCCUPIED"
   },
   {
    "number": "T-05",
    "capacity": 6,
    "location": "Main hall",
    "status": "FREE"
   },
   {
    "number": "T-06",
    "capacity": 4,
    "location": "Terrace",
    "status": "RESERVED"
   },
   {
    "number": "T-07",
    "capacity": 8,
    "location": "Private room",
    "status": "FREE"
   },
   {
    "number": "T-08",
    "capacity": 2,
    "location": "Bar",
    "status": "OCCUPIED"
   }
  ],
  "b2": [
   {
    "number": "A-01",
    "capacity": 2,
    "location": "Gate side",
    "status": "FREE"
   },
   {
    "number": "A-02",
    "capacity": 4,
    "location": "Lounge",
    "status": "FREE"
   },
   {
    "number": "A-03",
    "capacity": 4,
    "location": "Lounge",
    "status": "FREE"
   }
  ]
 },
 "customers": [
  {
   "fullName": "Laylo Hasanova",
   "email": "laylo.h@example.com",
   "phone": "+998 90 000 11 01",
   "lastVisitedDaysAgo": null
  },
  {
   "fullName": "Timur Ergashev",
   "email": "timur.e@example.com",
   "phone": "+998 90 000 11 02",
   "lastVisitedDaysAgo": null
  },
  {
   "fullName": "Dilnoza Rashidova",
   "email": "dilnoza.r@example.com",
   "phone": "+998 90 000 11 03",
   "lastVisitedDaysAgo": null
  },
  {
   "fullName": "Anvar Sobirov",
   "email": null,
   "phone": "+998 90 000 11 04",
   "lastVisitedDaysAgo": null
  },
  {
   "fullName": "Kamola Yuldasheva",
   "email": "kamola.y@example.com",
   "phone": "+998 90 000 11 05",
   "lastVisitedDaysAgo": 1
  },
  {
   "fullName": "Oybek Mirzaev",
   "email": "oybek.m@example.com",
   "phone": "+998 90 000 11 06",
   "lastVisitedDaysAgo": null
  }
 ],
 "reservations": [
  {
   "table": "T-06",
   "customer": 0,
   "guests": 4,
   "at": [
    "quarter",
    30
   ],
   "status": "CONFIRMED",
   "notes": "Terrace please — one high chair"
  },
  {
   "table": "T-05",
   "customer": 1,
   "guests": 6,
   "at": [
    "quarter",
    180
   ],
   "status": "CONFIRMED",
   "notes": "Business dinner"
  },
  {
   "table": "T-07",
   "customer": 2,
   "guests": 8,
   "at": [
    "day",
    1,
    "19:00"
   ],
   "status": "CONFIRMED",
   "notes": "Birthday — cake at 20:30"
  },
  {
   "table": "T-03",
   "customer": 3,
   "guests": 2,
   "at": [
    "day",
    1,
    "13:00"
   ],
   "status": "CONFIRMED",
   "notes": null
  },
  {
   "table": "T-04",
   "customer": 4,
   "guests": 4,
   "at": [
    "day",
    -1,
    "19:30"
   ],
   "status": "CHECKED_IN",
   "notes": null
  }
 ],
 "orders": [
  {
   "table": "T-03",
   "status": "PREPARING",
   "at": [
    "ago",
    25
   ],
   "seats": {
    "1": [
     [
      "Tashkent Plov",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ],
    "2": [
     [
      "Lamb Shashlik",
      1
     ],
     [
      "Ayran",
      1
     ]
    ],
    "3": [
     [
      "Lagman",
      1
     ]
    ]
   },
   "bill": null
  },
  {
   "table": "T-01",
   "status": "RECEIVED",
   "at": [
    "ago",
    4
   ],
   "seats": {
    "1": [
     [
      "Beef Samsa",
      2
     ],
     [
      "Lentil Soup",
      1
     ]
    ],
    "2": [
     [
      "Grilled Chicken",
      1
     ],
     [
      "Fresh Lemonade",
      1
     ]
    ]
   },
   "bill": null
  },
  {
   "table": "T-04",
   "status": "COMPLETE",
   "at": [
    "ago",
    55
   ],
   "seats": {
    "1": [
     [
      "Manti",
      1
     ],
     [
      "Fresh Lemonade",
      1
     ]
    ],
    "2": [
     [
      "Tashkent Plov",
      1
     ],
     [
      "Napoleon Cake",
      1
     ]
    ],
    "3": [
     [
      "Achichuk Salad",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ],
    "4": [
     [
      "Lamb Shashlik",
      1
     ],
     [
      "Espresso",
      1
     ]
    ]
   },
   "bill": {
    "paid": false,
    "after": 50,
    "amount": 54.7,
    "tax": 5.47,
    "tip": 0.0
   }
  },
  {
   "table": "T-08",
   "status": "COMPLETE",
   "at": [
    "ago",
    14
   ],
   "seats": {
    "1": [
     [
      "Beef Samsa",
      1
     ],
     [
      "Espresso",
      1
     ]
    ],
    "2": [
     [
      "Lentil Soup",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ]
   },
   "bill": null
  },
  {
   "table": "T-08",
   "status": "COMPLETE",
   "at": [
    "ago",
    185
   ],
   "seats": {
    "1": [
     [
      "Lagman",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ],
    "2": [
     [
      "Manti",
      1
     ],
     [
      "Chak-chak",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 60,
    "tip": 0.0,
    "method": "CASH",
    "tendered": 40.0,
    "amount": 27.2,
    "tax": 2.72,
    "total": 29.92
   }
  },
  {
   "table": "T-02",
   "status": "COMPLETE",
   "at": [
    "ago",
    125
   ],
   "seats": {
    "1": [
     [
      "Lamb Shashlik",
      1
     ],
     [
      "Fresh Lemonade",
      1
     ]
    ],
    "2": [
     [
      "Tashkent Plov",
      1
     ],
     [
      "Ayran",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 55,
    "tip": 3.0,
    "method": "CREDIT_CARD",
    "name": "Oybek Mirzaev",
    "last4": "4821",
    "amount": 31.3,
    "tax": 3.13,
    "total": 37.43
   }
  },
  {
   "table": "T-05",
   "status": "COMPLETE",
   "at": [
    "day",
    -1,
    "19:40"
   ],
   "seats": {
    "1": [
     [
      "Tashkent Plov",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ],
    "2": [
     [
      "Lamb Shashlik",
      1
     ]
    ],
    "3": [
     [
      "Lamb Shashlik",
      1
     ],
     [
      "Ayran",
      1
     ]
    ],
    "4": [
     [
      "Manti",
      1
     ]
    ],
    "5": [
     [
      "Grilled Chicken",
      1
     ],
     [
      "Fresh Lemonade",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 70,
    "tip": 6.0,
    "method": "CREDIT_CARD",
    "name": "Kamola Yuldasheva",
    "last4": "1907",
    "amount": 70.6,
    "tax": 7.06,
    "total": 83.66
   }
  },
  {
   "table": "T-02",
   "status": "COMPLETE",
   "at": [
    "day",
    -1,
    "13:10"
   ],
   "seats": {
    "1": [
     [
      "Lagman",
      1
     ],
     [
      "Espresso",
      1
     ]
    ],
    "2": [
     [
      "Achichuk Salad",
      1
     ],
     [
      "Lentil Soup",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 45,
    "tip": 0.0,
    "method": "CASH",
    "tendered": 30.0,
    "amount": 21.9,
    "tax": 2.19,
    "total": 24.09
   }
  },
  {
   "table": "T-07",
   "status": "COMPLETE",
   "at": [
    "day",
    -2,
    "20:00"
   ],
   "seats": {
    "1": [
     [
      "Tashkent Plov",
      1
     ]
    ],
    "2": [
     [
      "Tashkent Plov",
      1
     ]
    ],
    "3": [
     [
      "Lamb Shashlik",
      1
     ]
    ],
    "4": [
     [
      "Lamb Shashlik",
      1
     ]
    ],
    "5": [
     [
      "Manti",
      1
     ],
     [
      "Napoleon Cake",
      1
     ]
    ],
    "6": [
     [
      "Grilled Chicken",
      1
     ],
     [
      "Napoleon Cake",
      1
     ],
     [
      "Green Tea Pot",
      2
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 90,
    "tip": 8.0,
    "method": "CHECK",
    "bank": "Kapitalbank",
    "check": "000731",
    "amount": 90.2,
    "tax": 9.02,
    "total": 107.22
   }
  },
  {
   "table": "T-03",
   "status": "COMPLETE",
   "at": [
    "day",
    -3,
    "19:15"
   ],
   "seats": {
    "1": [
     [
      "Lagman",
      1
     ],
     [
      "Ayran",
      1
     ]
    ],
    "2": [
     [
      "Manti",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ],
    "3": [
     [
      "Beef Samsa",
      2
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 60,
    "tip": 2.0,
    "method": "CREDIT_CARD",
    "name": "Timur Ergashev",
    "last4": "3310",
    "amount": 31.9,
    "tax": 3.19,
    "total": 37.09
   }
  },
  {
   "table": "T-08",
   "status": "COMPLETE",
   "at": [
    "day",
    -3,
    "16:30"
   ],
   "seats": {
    "1": [
     [
      "Espresso",
      1
     ],
     [
      "Napoleon Cake",
      1
     ]
    ],
    "2": [
     [
      "Fresh Lemonade",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 30,
    "tip": 0.0,
    "method": "CASH",
    "tendered": 20.0,
    "amount": 11.6,
    "tax": 1.16,
    "total": 12.76
   }
  },
  {
   "table": "T-04",
   "status": "COMPLETE",
   "at": [
    "day",
    -4,
    "19:00"
   ],
   "seats": {
    "1": [
     [
      "Tashkent Plov",
      1
     ]
    ],
    "2": [
     [
      "Grilled Chicken",
      1
     ]
    ],
    "3": [
     [
      "Lagman",
      1
     ],
     [
      "Chak-chak",
      1
     ]
    ],
    "4": [
     [
      "Achichuk Salad",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 65,
    "tip": 4.0,
    "method": "CREDIT_CARD",
    "name": "Anvar Sobirov",
    "last4": "0442",
    "amount": 45.0,
    "tax": 4.5,
    "total": 53.5
   }
  },
  {
   "table": "T-06",
   "status": "COMPLETE",
   "at": [
    "day",
    -5,
    "18:20"
   ],
   "seats": {
    "1": [
     [
      "Lamb Shashlik",
      1
     ],
     [
      "Ayran",
      1
     ]
    ],
    "2": [
     [
      "Manti",
      1
     ],
     [
      "Fresh Lemonade",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 55,
    "tip": 0.0,
    "method": "CASH",
    "tendered": 50.0,
    "amount": 30.2,
    "tax": 3.02,
    "total": 33.22
   }
  },
  {
   "table": "T-01",
   "status": "COMPLETE",
   "at": [
    "day",
    -5,
    "12:40"
   ],
   "seats": {
    "1": [
     [
      "Lentil Soup",
      1
     ],
     [
      "Beef Samsa",
      1
     ]
    ],
    "2": [
     [
      "Achichuk Salad",
      1
     ],
     [
      "Green Tea Pot",
      1
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 40,
    "tip": 0.0,
    "method": "CASH",
    "tendered": 20.0,
    "amount": 15.5,
    "tax": 1.55,
    "total": 17.05
   }
  },
  {
   "table": "T-05",
   "status": "COMPLETE",
   "at": [
    "day",
    -6,
    "20:10"
   ],
   "seats": {
    "1": [
     [
      "Tashkent Plov",
      1
     ]
    ],
    "2": [
     [
      "Tashkent Plov",
      1
     ]
    ],
    "3": [
     [
      "Lagman",
      1
     ]
    ],
    "4": [
     [
      "Manti",
      1
     ]
    ],
    "5": [
     [
      "Napoleon Cake",
      2
     ],
     [
      "Green Tea Pot",
      2
     ]
    ]
   },
   "bill": {
    "paid": true,
    "after": 75,
    "tip": 5.0,
    "method": "CREDIT_CARD",
    "name": "Laylo Hasanova",
    "last4": "5528",
    "amount": 60.0,
    "tax": 6.0,
    "total": 71.0
   }
  }
 ]
};
