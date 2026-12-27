# Starter Kit

The words this project uses for its services, for the people who use them, and for how requests are trusted.

## Language

### Services

**Gateway**:
The single entry point for clients. It decides which **Service** gets a request.
_Avoid_: Proxy, edge server

**Service**:
A program with its own API and its own database. It reaches another service's data only through that service's API.
_Avoid_: App, module, microservice

**Template service**:
The example **Service** that new ones are copied from. It is not meant to be edited into a real one.
_Avoid_: Sample, demo, boilerplate

**Shared module**:
Code that every **Service** includes in its build. It does not run by itself.
_Avoid_: Library, common service

**Event**:
Something that has happened in one **Service**, announced so that others can react to it. Its name says what happened, such as `user-signed-up`.
_Avoid_: Message, command, notification

**Outbox**:
Where a **Service** keeps its **Events** until they have been sent.
_Avoid_: Queue, buffer

**Optional part**:
A piece of the stack that is off until its name is listed in `COMPOSE_PROFILES`.
_Avoid_: Add-on, plugin, extra

### People and trust

**User**:
A person who has signed up, and so has an **Account**.
_Avoid_: Member, customer

**Account**:
What the user service keeps about one **User**: name, username, email and whether it is confirmed, password, **Status** and **Roles**.
_Avoid_: Profile

**Status**:
Whether an **Account** can be used to sign in. Only an active one can.
_Avoid_: State, enabled flag

**Role**:
What a **User** may do: `USER` or `ADMIN`.
_Avoid_: User type, permission, authority

**Sign-in**:
One time that a **User** signed in on one device. It lasts until they sign out, their **Account** is no longer active, or it expires. Every **Access token** belongs to one.
_Avoid_: Session, login

**Email link**:
A link sent to a **User** to choose a new password or to confirm their email address. It works once and expires.
_Avoid_: Magic link, verification code

**Access token**:
Signed proof of who the **Caller** is and which **Roles** they have, valid for a limited time and in one place: at the **Gateway**, or at one **Service**.
_Avoid_: Session, API key

**Token exchange**:
Swapping an **Access token** for one that works at another **Service**, for the same **Caller**.
_Avoid_: Token relay, impersonation

**Service secret**:
How the **Gateway** or a **Service** proves which one it is during a **Token exchange**.
_Avoid_: API key, client password

**Caller**:
The **User** on whose behalf a request is made, also when one **Service** calls another.
_Avoid_: Session user, principal, current account
